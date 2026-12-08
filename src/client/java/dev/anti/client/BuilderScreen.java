package dev.anti.client;

import dev.anti.build.PaletteStore;
import dev.anti.build.Chat;
import dev.anti.architecture.InfraCatalog;
import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.InfraOptions;
import dev.anti.config.CornerSet;
import dev.anti.config.CornerStyle;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.BuildingStyle;
import dev.anti.config.EndWall;
import dev.anti.config.HouseStyle;
import dev.anti.config.SpecValidator;
import dev.anti.config.Terrain;
import dev.anti.config.Variability;
import dev.anti.config.WindowGlass;
import dev.anti.core.Role;
import dev.anti.materials.Palette;
import dev.anti.materials.WoodenPalette;
import dev.anti.menu.InfraLabels;
import dev.anti.menu.MenuLabels;
import dev.anti.transport.TransportKind;
import dev.anti.transport.VehicleLibrary;
import dev.anti.transport.VehicleModel;
import dev.anti.transport.VehiclePlans;
import dev.anti.transport.VehicleScheme;
import dev.anti.menu.MenuModel;
import dev.anti.menu.PresetStore;
import dev.anti.build.BuildRequest;
import dev.anti.menu.VoxelRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.FormattedCharSequence;

import dev.anti.client.Theme.ThemedButton;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.IntConsumer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Меню строителя. Вся логика (проверка параметров, план, предпросмотр, команда) живёт в {@link MenuModel}
 * и {@link VoxelRenderer}; здесь только виджеты и отрисовка. Предпросмотр строится из того же плана, что и
 * настоящая стройка: 3D (тяните мышью — вращение, колесо — масштаб). Цвета и текстуры берутся из блоков
 * выбранной палитры. Кнопка «Построить» («Новая схема») ставит дом голограммой (см. {@link Holograms}); по Enter
 * сервер получает ту же команду /anti build с местом голограммы. «Обновить схему» меняет параметры активной на месте.
 */
public final class BuilderScreen extends Screen {
    private static final int PANEL_W = 210;

    /**
     * Знак горизонтальной дельты перетаскивания. 26.3 считает дельту перетаскивания из позиции
     * курсора ({@code MouseHandler#onMove}: {@code accumulatedDX = xpos - this.xpos}), а позицию под
     * этим окружением (Plasma 6/Wayland + XWayland, см. «falling back to XWayland» в логе) SDL3
     * отдаёт по X в обратную сторону — проверено запуском: движение мышью вправо крутило модель
     * влево. По вертикали (pitch) знак правильный, поэтому разворачиваем только X.
     * Set 1.0 — если вращение снова станет «правильным» само.
     */
    static final double DRAG_X_SIGN = -1.0;

    /**
     * Потолок числа лучей за один пересчёт предпросмотра (лучи считаются на процессоре):
     * 1.2M лучей — это ~45 мс на замеренном железе. Кадр считается вне потока интерфейса, но
     * потолок держим: больше — только бессмысленно жечь ядра на ненужные пиксели.
     */
    static final long PREVIEW_PIXEL_BUDGET = 1_200_000L;

    /** Фильтр поля seed: только hex-символы (длину держит EditBox#setMaxLength). Тот же инвариант, что регулярка `[0-9a-fA-F]{0,6}` в 1.21.1. */
    static boolean isHexSeed(String input) {
        return input.matches("[0-9a-fA-F]*");
    }

    private final MenuModel model = MenuModel.defaults();
    private final MenuPreferences.UiState savedUi = new MenuPreferences.UiState();
    private final Preview3D preview3D = new Preview3D();
    private final Map<Role, Integer> paletteColors = new EnumMap<>(Role.class);
    private int page;
    /** Вид предпросмотра: голограмма, цвета мода (блоки палитры) или текстуры Minecraft. */
    enum PreviewMode {
        HOLOGRAM("Голограмма"), MOD("Мод"), MINECRAFT("Minecraft");

        final String label;

        PreviewMode(String label) {
            this.label = label;
        }
    }

    private PreviewMode previewMode = PreviewMode.MINECRAFT;
    private MenuModel.Evaluation evaluation;
    private VoxelRenderer renderer;
    private double yaw = 30;
    private double pitch = 25;
    private double zoom = 1.0;
    private boolean autoRotate;
    private boolean dirty3d = true;
    /** Экземпляр {@code BlockStateModelSet}, из которого взяты текущие пиксели спрайтов; смена ссылки = была перезагрузка ресурсов. */
    private Object bakedModelSet;
    private boolean draggingPreview;
    private int tickCounter;
    /**
     * План и кадр предпросмотра считаются вне потока интерфейса: полный интерьер — это десятки
     * миллисекунд, кадр до потолка бюджета — ещё ~45; на каждом движении мыши меню стояло наглухо.
     */
    private static final ExecutorService PLANNER = worker("anti-plan");
    private static final ExecutorService PAINTER = worker("anti-frame");

    private static ExecutorService worker(String name) {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Номер пересчёта плана: снимок старше текущего отбрасывается и в очереди, и в результате. */
    private final AtomicLong epoch = new AtomicLong();
    /** Последний запрошенный и последний увиденный экраном пересчёт: если они различаются, экран отстаёт. */
    private long queuedStamp;
    private long appliedStamp;
    /** Готовый план из фонового потока; забирает его поток интерфейса. */
    private volatile Plan readyPlan;
    /** Готовый кадр из фонового потока: после публикации рабочий поток буфер больше не пишет. */
    private volatile Frame readyFrame;
    /** Кадр, который сейчас считается; новый ставится в очередь только после него. */
    private Frame inflight;
    /** Два буфера по кругу: пока интерфейс поднимает на видеокарту один, рабочий поток пишет другой. */
    private int[] frameA = new int[0];
    private int[] frameB = new int[0];
    private boolean nextFrameIsA = true;
    /** Пиксели спрайтов: снимаются с атласа только при смене палитры, блоков образцов или ресур-пака. */
    private int[][] cachedTextures;
    private String cachedTexturesPalette;
    private List<String> cachedTexturesLiterals = List.of();
    private int[] cachedColors;
    private String cachedColorsPalette;
    private VoxelRenderer cachedColorsRenderer;

    /** Готовый план из фонового потока. */
    private record Plan(long stamp, MenuModel.Evaluation evaluation, VoxelRenderer renderer) {}

    /** Что именно рисовать: снимок всего, что влияет на кадр. */
    private record Shot(VoxelRenderer renderer, int[] colors, int[][] textures, VoxelRenderer.Style style,
                        double yaw, double pitch, double zoom, int width, int height) {}

    /** Кадр и запрос, из которого он взят. */
    private record Frame(int[] pixels, Shot shot) {}
    private EditBox seedField;

    public BuilderScreen() {
        super(dev.anti.lang.Lang.lit("ANTI — строитель домов"));
        MenuPreferences.load(model, savedUi);
        // есть активная схема (дом, дорога или перекрёсток квартала) — меню открывается с её параметрами
        Hologram active = Holograms.active();
        if (active != null) {
            BuildRequest.parse(active.command).flatMap(BuildRequest::spec).ifPresent(model::load);
        }
        page = savedUi.page;
        previewMode = PreviewMode.values()[Math.floorMod(savedUi.previewMode, PreviewMode.values().length)];
        yaw = savedUi.yaw;
        pitch = savedUi.pitch;
        zoom = savedUi.zoom;
        autoRotate = savedUi.autoRotate;
        recomputeNow();
    }

    /** Вызывается редактором палитр после сохранения: выбирает новую палитру. */
    void useAfterSave(String paletteId) {
        model.paletteId = paletteId;
        // removed() с сохранением настроек уже отработал на переходе в палитровый экран
        // (Gui#setScreen зовёт removed() до открытия нового), поэтому пишем сразу — иначе выбор палитры
        // отсутствует в файле, пока строительное меню не закроют повторно.
        MenuPreferences.save(model, savedUi);
    }

    /** Библиотека сохранений вернула параметры в модель: пересчитывает здание и предпросмотр. */
    private void presetLoaded() {
        scroll = 0;
        recompute();
        dirty3d = true;
        refreshPaletteColors();
        MenuPreferences.save(model, savedUi);
    }

    /** Применяет тип, выбранный на отдельном экране настроек, и обновляет предпросмотр. */
    void selectBuildingType(BuildingType type) {
        if (type != model.type) {
            scroll = 0;
        }
        model.setType(type);
        dirty3d = true;
        // план пересчитывает refreshPaletteColors() — вторым планированием та же работа не окупается
        refreshPaletteColors();
        rebuildLayout();
    }

    // ---------- виджеты ----------

    /** Верх прокручиваемой части панели: над ней категория, подкатегория и вкладки. */
    private static final int CONTENT_TOP = 78;
    /** Высота блока кнопок действий внизу панели. */
    private static final int ACTIONS_H = 100;
    private static final int GAP = 3;
    private static final int HEADER = 14;
    private static final int HALF = (PANEL_W - 4) / 2;

    /** Заголовок секции панели: y — в координатах содержимого (до прокрутки). */
    private record Header(String text, int y) {}

    private final List<Header> headers = new ArrayList<>();
    /** Курсор раскладки панели (y следующей строки в координатах содержимого) и полная высота содержимого. */
    private int cursor;
    private int contentHeight;
    private int scroll;
    /** Пересборка виджетов, которой не нужен новый план: прокрутка панели и перестройка подписей после {@link #recompute()}. */
    private boolean layoutOnlyRebuild;
    private RadialMenu radial;

    private int contentBottom() {
        return height - ACTIONS_H - 4;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight - (contentBottom() - CONTENT_TOP));
    }

    /**
     * Пересборка виджетов без планирования: {@link #init()} в конце всегда зовёт
     * {@link #refreshPaletteColors()}, а тот — полный фоновый пересчёт плана. Прокрутке панели и
     * перестройке подписей после {@link #recompute()} новый план не нужен.
     */
    private void rebuildLayout() {
        boolean previous = layoutOnlyRebuild; // вложенная пересборка (clamp прокрутки из init) не должна сбрасывать флаг наружу
        layoutOnlyRebuild = true;
        try {
            rebuildWidgets();
        } finally {
            layoutOnlyRebuild = previous;
        }
    }

    @Override
    protected void init() {
        headers.clear();
        int x = 10;
        // категория и подкатегория выбираются круговым меню
        addRenderableWidget(choiceAt(x, 6, PANEL_W, "Категория", BuildingType.values(), model.type, this::selectBuildingType,
                (m, v) -> m.setType(v)));
        subcategory(x, 30);
        String[] pages = model.type == BuildingType.INFRASTRUCTURE ? new String[] {"Дорога", "Тротуар", "Материалы"}
                : model.type == BuildingType.TRANSPORT ? new String[] {"Машина", "Цвет"}
                : new String[] {"Размер", "Фасад", "Материалы"};
        int pw = (PANEL_W - 8) / 3;
        for (int i = 0; i < pages.length; i++) {
            final int target = i;
            ThemedButton b = ThemedButton.builder(dev.anti.lang.Lang.lit(pages[i]), btn -> {
                page = target;
                scroll = 0;
                rebuildLayout();
            }).bounds(x + i * (pw + 4), 56, pw, 18).build();
            b.selected = i == page;
            addRenderableWidget(b);
        }
        cursor = 0;
        switch (page) {
            case 0 -> pageSize(x);
            case 1 -> pageFacade(x);
            default -> pageMaterials(x);
        }
        contentHeight = cursor;
        if (scroll > maxScroll()) {
            scroll = maxScroll();
            rebuildLayout();
            return;
        }
        actions(x);

        // Верхний ряд над предпросмотром: вращение, вид (три кнопки) и сброс вида; сам предпросмотр занимает всё место ниже.
        int vx = previewLeft();
        int ty = 4;
        addRenderableWidget(new Check(vx, ty, 86, 16, "Вращение", autoRotate, v -> autoRotate = v));
        // Ряд прижат к правому краю: на узком окне (или при крупном GUI-масштабе) кнопки режимов сжимаются,
        // а не наползают на «Сбросить вид», который всегда сидит в правом краю.
        int resetW = 100;
        int gap = 2;
        int from = vx + 90;
        int free = width - 10 - resetW - gap - from;
        int modeW = Math.min(72, Math.max(40, (free - 2 * gap) / PreviewMode.values().length));
        int mx = from;
        for (PreviewMode mode : PreviewMode.values()) {
            ThemedButton b = ThemedButton.builder(dev.anti.lang.Lang.lit(mode.label), btn -> {
                previewMode = mode;
                dirty3d = true;
                rebuildLayout();
            }).bounds(mx, ty, modeW, 16).build();
            b.selected = mode == previewMode;
            addRenderableWidget(b);
            mx += modeW + gap;
        }
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Библиотека"),
                b -> minecraft.gui.setScreen(new LibraryScreen(this, model, this::presetLoaded)))
                .bounds(width - 10 - 100 - 4 - 100, ty, 100, 16).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Сбросить вид"), b -> {
            yaw = 30;
            pitch = 25;
            zoom = 1.0;
            dirty3d = true;
        }).bounds(width - 10 - resetW, ty, resetW, 16).build());
        refreshPaletteColors();
    }

    /** Подкатегория под категорией: у комплексов — вид, у частного дома — стиль дома, у дороги — её конец, у остальных — стиль. */
    private void subcategory(int x, int y) {
        switch (model.type) {
            case COMPLEX -> addRenderableWidget(choiceAt(x, y, PANEL_W, "Комплекс", ComplexKind.values(), model.complexKind,
                    model::setComplexKind, MenuModel::setComplexKind));
            // цвета палитры и пересчёт плана сделает init() сразу после выбора (см. выбор в круговом меню)
            case PRIVATE_HOUSE -> addRenderableWidget(choiceAt(x, y, PANEL_W, "Стиль дома", HouseStyle.values(), model.houseStyle,
                    v -> houseStyle(model, v), BuilderScreen::houseStyle));
            case TRANSPORT -> addRenderableWidget(choiceAt(x, y, PANEL_W, "Подкатегория", TransportKind.values(), model.transport.kind(),
                    v -> model.setTransport(model.transport.withKind(v)), (m, v) -> m.setTransport(m.transport.withKind(v))));
            case INFRASTRUCTURE -> addRenderableWidget(choiceAt(x, y, PANEL_W, "Конец дороги", InfraOptions.End.values(), model.infra.end(),
                    v -> model.setInfra(model.infra.withEnd(v)), (m, v) -> m.setInfra(m.infra.withEnd(v))));
            default -> addRenderableWidget(choiceAt(x, y, PANEL_W, "Стиль здания", BuildingStyle.forType(model.type), model.buildingStyle,
                    v -> model.buildingStyle = v, (m, v) -> m.buildingStyle = v));
        }
    }

    /** Стиль частного дома вместе с его излюбленной крышей и свесом. */
    private static void houseStyle(MenuModel m, HouseStyle v) {
        m.houseStyle = v;
        m.roof = v.preferredRoof();
        m.roofOverhang = v.preferredOverhang();
    }

    /** Кнопки действий внизу панели: главная — «Построить», под ней проверка, файл, квартал, перекраска и выход. */
    private void actions(int x) {
        int by = height - ACTIONS_H;
        boolean hasHologram = Holograms.active() != null;
        ThemedButton build = ThemedButton.builder(dev.anti.lang.Lang.lit(hasHologram ? "Новая схема" : "Построить"), b -> send(true))
                .bounds(x, by, 118, 22).build();
        build.selected = true;
        addRenderableWidget(build);
        ThemedButton update = ThemedButton.builder(dev.anti.lang.Lang.lit("Обновить схему"), b -> updateHologram())
                .bounds(x + 122, by, PANEL_W - 122, 22).build();
        update.active = hasHologram;
        addRenderableWidget(update);
        int third = (PANEL_W - 8) / 3;
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Проверить"), b -> send(false))
                .bounds(x, by + 26, third, 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit(".schem"), b -> export())
                .bounds(x + third + 4, by + 26, third, 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Квартал…"), b -> ConfirmLinkScreen.confirmLinkNow(this, URI.create("https://t.me/Antibild")))
                .bounds(x + 2 * (third + 4), by + 26, PANEL_W - 2 * (third + 4), 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("В библиотеку"), b -> saveToLibrary())
                .bounds(x, by + 50, PANEL_W, 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Перекрасить последний"), b -> repaint())
                .bounds(x, by + 74, 132, 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Закрыть"), b -> onClose())
                .bounds(x + 136, by + 74, PANEL_W - 136, 20).build());
    }


    // ---------- раскладка панели: секции, строки, пары ----------

    private void section(String text) {
        if (cursor > 0) {
            cursor += 2;
        }
        headers.add(new Header(text, cursor));
        cursor += HEADER;
    }

    /** Виджет на своей строке; вне видимой части панели он скрыт (панель прокручивается колесом). */
    private <W extends AbstractWidget> W row(W w) {
        place(w, cursor);
        cursor += w.getHeight() + GAP;
        return w;
    }

    /** Два виджета в одну строку (обычно — ползунки пополам). */
    private void pair(AbstractWidget a, AbstractWidget b) {
        place(a, cursor);
        place(b, cursor);
        cursor += Math.max(a.getHeight(), b.getHeight()) + GAP;
    }

    private void place(AbstractWidget w, int y) {
        int sy = CONTENT_TOP + y - scroll;
        w.setY(sy);
        w.visible = sy >= CONTENT_TOP && sy + w.getHeight() <= contentBottom();
        addRenderableWidget(w);
    }

    private IntSlider slider(String label, int min, int max, int value, IntConsumer onChange) {
        return new IntSlider(10, 0, PANEL_W, 20, label, min, max, value, onChange);
    }

    private IntSlider half(boolean right, String label, int min, int max, int value, IntConsumer onChange) {
        return new IntSlider(right ? 10 + HALF + 4 : 10, 0, HALF, 20, label, min, max, value, onChange);
    }

    private Check check(String label, boolean value, Consumer<Boolean> onChange) {
        return new Check(10, 0, PANEL_W, 16, label, value, onChange);
    }

    // ---------- страницы ----------

    /** Дорога: длина шагом в 3 блока, полосы и разметка; конец дороги — в подкатегории. */
    private void pageRoad(int x) {
        section("Проезжая часть");
        if (!model.infra.standalone()) {
            row(slider("Длина (шагов по 3)", 1, 100, Math.max(1, model.depth / InfraOptions.LANE),
                    v -> { model.depth = v * InfraOptions.LANE; recompute(); }));
        }
        row(slider(model.infra.oneWay() ? "Полос (в одну сторону)" : "Полос в каждую сторону", 1, InfraOptions.MAX_LANES,
                model.infra.lanes(), v -> { model.setInfra(model.infra.withLanes(v)); recompute(); }));
        row(check("Односторонняя дорога", model.infra.oneWay(), v -> {
            model.setInfra(model.infra.withOneWay(v));
            recompute();
            rebuildLayout();
        }));
        row(check("Только перекрёсток (без длинной дороги)", model.infra.standalone(), v -> {
            model.setInfra(model.infra.withStandalone(v));
            recompute();
            dirty3d = true;
            rebuildLayout();
        }));
        section("Разметка");
        if (!model.infra.oneWay()) {
            row(choice("Разделитель", InfraOptions.Center.values(), model.infra.center(), (m, v) -> m.setInfra(m.infra.withCenter(v))));
        }
        row(choice("Линия между полосами", InfraOptions.LaneLine.values(), model.infra.laneLine(),
                (m, v) -> m.setInfra(m.infra.withLaneLine(v))));
        row(check("Стрелки направления", model.infra.arrows(), v -> { model.setInfra(model.infra.withArrows(v)); recompute(); }));
        row(check("Пешеходные переходы", model.infra.crosswalks(), v -> { model.setInfra(model.infra.withCrosswalks(v)); recompute(); }));
        row(check("Машины на дороге", model.infra.traffic(), v -> { model.setInfra(model.infra.withTraffic(v)); recompute(); }));
    }

    /** Тротуары, фонари, автобусы и оснащение перекрёстка. */
    private void pageSidewalk(int x) {
        section("Тротуары");
        pair(half(false, "Слева", 0, InfraOptions.MAX_WALK, model.infra.walkLeft(),
                        v -> { model.setInfra(model.infra.withWalkLeft(v)); recompute(); }),
                half(true, "Справа", 0, InfraOptions.MAX_WALK, model.infra.walkRight(),
                        v -> { model.setInfra(model.infra.withWalkRight(v)); recompute(); }));
        row(check("Ливнёвки в бордюре", model.infra.drains(), v -> { model.setInfra(model.infra.withDrains(v)); recompute(); }));
        section("Фонари");
        row(check("Фонари", model.infra.lamps(), v -> { model.setInfra(model.infra.withLamps(v)); recompute(); }));
        row(slider("Шаг фонарей (0 = по виду)", 0, InfraOptions.MAX_LAMP_GAP, model.infra.lampGap(),
                v -> { model.setInfra(model.infra.withLampGap(v)); recompute(); }));
        section("Автобусы");
        row(check("Автобусная полоса и остановки", model.infra.bus(), v -> { model.setInfra(model.infra.withBus(v)); recompute(); }));
        row(check("Остановки с двух сторон", model.infra.busBoth(), v -> { model.setInfra(model.infra.withBusBoth(v)); recompute(); }));
        section("Перекрёсток");
        row(check("Светофоры", model.infra.lights(), v -> { model.setInfra(model.infra.withLights(v)); recompute(); }));
        row(slider("Светофор (0 = по seed)", 0, InfraOptions.LIGHTS, model.infra.light(),
                v -> { model.setInfra(model.infra.withLight(v)); recompute(); }));
        row(check("Дорожные знаки", model.infra.signs(), v -> { model.setInfra(model.infra.withSigns(v)); recompute(); }));
        row(slider("Знак (0 = по seed)", 0, InfraOptions.SIGNS, model.infra.sign(),
                v -> { model.setInfra(model.infra.withSign(v)); recompute(); }));
    }

    /** Кнопка, открывающая список вариантов со значками блоков (как список палитр). */
    private ThemedButton picker(String label, String heading, List<InfraPickerScreen.Option> options, int current,
                                Consumer<Integer> setter) {
        String name = options.get(Math.max(0, Math.min(options.size() - 1, current))).name();
        return ThemedButton.builder(dev.anti.lang.Lang.lit(label + ": " + name + "  ▾"),
                        b -> minecraft.gui.setScreen(new InfraPickerScreen(this, heading, options, current, i -> {
                            setter.accept(i);
                            recompute();
                            dirty3d = true;
                        })))
                .bounds(10, 0, PANEL_W, 20).build();
    }

    static List<InfraPickerScreen.Option> pavingOptions() {
        List<InfraPickerScreen.Option> list = new ArrayList<>();
        for (int i = 0; i <= InfraOptions.PAVINGS; i++) {
            list.add(new InfraPickerScreen.Option(InfraLabels.paving(i), i == 0 ? List.of() : InfraCatalog.pavingBlocks(i, 5)));
        }
        return list;
    }

    private static List<InfraPickerScreen.Option> lampOptions() {
        List<InfraPickerScreen.Option> list = new ArrayList<>();
        for (int i = 0; i <= InfraOptions.LAMPS; i++) {
            list.add(new InfraPickerScreen.Option(InfraLabels.lamp(i), i == 0 ? List.of() : InfraCatalog.lampBlocks(i, 6)));
        }
        return list;
    }

    private static List<InfraPickerScreen.Option> stopOptions() {
        List<InfraPickerScreen.Option> list = new ArrayList<>();
        for (int i = 0; i <= InfraOptions.STOPS; i++) {
            list.add(new InfraPickerScreen.Option(InfraLabels.stop(i), InfraCatalog.stopBlocks(i)));
        }
        return list;
    }

    private static List<InfraPickerScreen.Option> stopMaterialOptions() {
        List<InfraPickerScreen.Option> list = new ArrayList<>();
        for (int i = 0; i <= InfraOptions.STOP_MATERIALS; i++) {
            list.add(new InfraPickerScreen.Option(InfraLabels.stopMaterial(i), InfraCatalog.stopMaterialBlocks(i)));
        }
        return list;
    }

    private static List<InfraPickerScreen.Option> fenceOptions() {
        List<InfraPickerScreen.Option> list = new ArrayList<>();
        for (InfraOptions.Fence fence : InfraOptions.Fence.values()) {
            list.add(new InfraPickerScreen.Option(MenuLabels.of(fence), InfraLabels.fenceBlocks(fence)));
        }
        return list;
    }

    /**
     * Материалы дороги: покрытие тротуара, ограда и фонари выбираются каждые отдельно; обычные палитры зданий на дорогу
     * не действуют.
     */
    private void pageInfraMaterials(int x) {
        section("Покрытие и ограда");
        row(picker("Покрытие тротуара", "Покрытие тротуара", pavingOptions(), model.infra.paving(),
                v -> model.setInfra(model.infra.withPaving(v))));
        row(picker("Ограда", "Ограда у проезжей части", fenceOptions(), model.infra.fence().ordinal(),
                v -> model.setInfra(model.infra.withFence(InfraOptions.Fence.values()[v]))));
        section("Фонари и остановки");
        row(picker("Фонари", "Фонари", lampOptions(), model.infra.lamp(), v -> model.setInfra(model.infra.withLamp(v))));
        row(picker("Остановка", "Вид остановки", stopOptions(), model.infra.stop(), v -> model.setInfra(model.infra.withStop(v))));
        row(picker("Материал остановки", "Материал остановки", stopMaterialOptions(), model.infra.stopMaterial(),
                v -> model.setInfra(model.infra.withStopMaterial(v))));
        generation();
    }

    /** Общее для материалов: вариативность, seed и рельеф. */
    private void generation() {
        section("Генерация");
        row(choiceText("Вариативность", Variability.values(), model.variability, v -> model.variability = v));
        seedField = new SeedField(font, 10, 0, 110, 20, dev.anti.lang.Lang.lit("Seed"));
        seedField.setMaxLength(6);
        seedField.setValue(model.seedText());
        seedField.setHint(dev.anti.lang.Lang.lit("seed"));
        seedField.setResponder(text -> {
            if (model.setSeedText(text)) {
                recompute();
            }
        });
        pair(seedField, ThemedButton.builder(dev.anti.lang.Lang.lit("Случайный"), b -> {
            model.rerollSeed();
            seedField.setValue(model.seedText());
        }).bounds(10 + 114, 0, PANEL_W - 114, 20).build());
        section("Местность");
        row(choiceText("Рельеф", Terrain.MENU, model.terrain, v -> model.terrain = v));
        detailRow();
    }

    /**
     * Детализация голограмм (то же, что клавиша B): «+» подробнее, «−» проще — полная, упрощённая, габариты. На слабом
     * компьютере схема с габаритами двигается без задержек; применяется сразу ко всем схемам и запоминается.
     */
    private void detailRow() {
        ThemedButton[] b = new ThemedButton[3];
        Runnable refresh = () -> {
            HologramDetail d = HologramDetail.current();
            b[1].setMessage(dev.anti.lang.Lang.lit("Детализация схем: " + d.label));
            b[0].active = d != HologramDetail.BOX;
            b[2].active = d != HologramDetail.FULL;
        };
        Consumer<Boolean> step = more -> {
            HologramDetail.step(more);
            Holograms.redetail();
            refresh.run();
        };
        b[0] = ThemedButton.builder(dev.anti.lang.Lang.lit("−"), w -> step.accept(false)).bounds(10, 0, 20, 20).build();
        b[1] = ThemedButton.builder(dev.anti.lang.Lang.lit(""), w -> {
            HologramDetail.next(); // по кругу, как B
            Holograms.redetail();
            refresh.run();
        }).bounds(10 + 24, 0, PANEL_W - 48, 20).build();
        b[2] = ThemedButton.builder(dev.anti.lang.Lang.lit("+"), w -> step.accept(true)).bounds(10 + PANEL_W - 20, 0, 20, 20).build();
        refresh.run();
        for (ThemedButton w : b) {
            place(w, cursor);
        }
        cursor += 20 + GAP;
    }

    /** Транспорт: образец машины подкатегории — список со значками блоков кузова. */
    private void pageVehicle(int x) {
        List<VehicleModel> models = VehicleLibrary.of(model.transport.kind());
        section("Машина");
        if (models.isEmpty()) {
            section("Для этой подкатегории образцов пока нет");
        } else {
            VehicleModel chosen = models.stream().filter(m -> m.id().equals(model.transport.vehicle())).findFirst().orElse(null);
            String shown = chosen == null ? "по seed" : chosen.label();
            row(ThemedButton.builder(dev.anti.lang.Lang.lit("Образец: " + shown + "  ▾"), b -> openVehicleGrid(models))
                    .bounds(10, 0, PANEL_W, 20).build());
            if (dev.anti.transport.TrainComposer.isTrain(chosen)) {
                trainControls(chosen);
            }
        }
        generation();
    }

    /**
     * Правка состава: число вагонов (от 1), кабина машиниста с одной или двух сторон и вагоны вперемешку из всех. По умолчанию — как
     * в образце; локомотив всегда по краю, посередине одни вагоны.
     */
    private void trainControls(VehicleModel train) {
        var t = model.transport;
        int wagons = t.wagons() == 0 ? dev.anti.transport.TrainComposer.sampleWagons(train) : t.wagons();
        int cabs = t.cabs() == 0 ? dev.anti.transport.TrainComposer.sampleCabs(train) : t.cabs();
        row(slider("Вагонов", 1, dev.anti.transport.TrainComposer.MAX_WAGONS, wagons,
                v -> { model.setTransport(model.transport.withWagons(v)); recompute(); }));
        row(check("Кабина машиниста с двух сторон", cabs == 2, v -> {
            model.setTransport(model.transport.withCabs(v ? 2 : 1));
            recompute();
        }));
        row(check("Вагоны вперемешку из всех", t.mix(), v -> {
            model.setTransport(model.transport.withMix(v));
            recompute();
        }));
    }

    /** Шахматка машин подкатегории: картинки с текстурами Minecraft в выбранных сейчас тоне и цвете. */
    private void openVehicleGrid(List<VehicleModel> models) {
        VehicleScheme scheme = model.transport.scheme();
        int[] base = baseColors();
        int[][] roleTextures = BlockTextures.load(minecraft, PaletteStore.get(model.paletteId).orElse(null));
        minecraft.gui.setScreen(new VehicleGridScreen(this, "Образец машины", models, model.transport.vehicle(),
                m -> vehicleTask(m, scheme, base, roleTextures),
                m -> m.length() + "×" + m.width() + "×" + m.height(),
                id -> {
                    model.setTransport(model.transport.withVehicle(id));
                    recompute();
                    dirty3d = true;
                }));
    }

    /**
     * Картинка машины в заданной перекраске, с текстурами Minecraft. Спрайты блоков снимаются с атласа здесь, на потоке экрана,
     * а возвращённая задача только рисует и годится для фонового потока; одинаковые запросы не пересчитываются.
     */
    private IntFunction<int[]> vehicleTask(VehicleModel m, VehicleScheme scheme, int[] base, int[][] roleTextures) {
        VoxelRenderer r = VoxelRenderer.of(VehiclePlans.plan(m, scheme));
        int[] colors = withLiterals(base, r);
        int[][] textures = BlockTextures.withLiterals(minecraft, roleTextures, r.literals());
        String key = "vehicle|" + m.id() + "|" + scheme.tone() + "|" + scheme.dye() + "|";
        return px -> THUMBS.computeIfAbsent(key + px, k -> r.render(px, px, 35, 28, 1.1, colors, textures, VoxelRenderer.Style.PLAIN));
    }

    /** Круговое меню цвета кузова: на каждой плитке — текущая машина в этом цвете. */
    private void openDyeRadial() {
        closeRadial();
        VehicleModel shown = dev.anti.architecture.TransportStrategy.model(model.rawSpec());
        VehicleScheme.Tone tone = model.transport.tone();
        int[] base = baseColors();
        int[][] roleTextures = BlockTextures.load(minecraft, PaletteStore.get(model.paletteId).orElse(null));
        List<String> dyes = new ArrayList<>();
        dyes.add("");
        dyes.addAll(VehicleScheme.DYES);
        List<RadialMenu.Option> options = new ArrayList<>();
        for (String dye : dyes) {
            IntFunction<int[]> picture = shown == null ? null
                    : vehicleTask(shown, new VehicleScheme(tone, dye.isEmpty() ? null : dye), base, roleTextures);
            options.add(new RadialMenu.Option(dye.isEmpty() ? dev.anti.lang.Lang.tr("как в образце") : MenuLabels.dye(dye), picture));
        }
        radial = new RadialMenu("Цвет кузова", options, Math.max(0, dyes.indexOf(model.transport.dye())), width, height, i -> {
            model.setTransport(model.transport.withDye(dyes.get(i)));
            recompute();
            dirty3d = true;
            rebuildLayout();
        });
    }

    /** Транспорт: тон материалов и цвет кузова. */
    private void pageVehicleColor(int x) {
        section("Цвет");
        row(choice("Тон", VehicleScheme.Tone.values(), model.transport.tone(), (m, v) -> m.setTransport(m.transport.withTone(v))));
        String dye = model.transport.dye();
        row(ThemedButton.builder(dev.anti.lang.Lang.lit("Цвет кузова: " + (dye.isEmpty() ? "как в образце" : MenuLabels.dye(dye)) + "  ▾"),
                b -> openDyeRadial()).bounds(10, 0, PANEL_W, 20).build());
    }

    private void pageSize(int x) {
        if (model.type == BuildingType.INFRASTRUCTURE) {
            pageRoad(x);
            return;
        }
        if (model.type == BuildingType.TRANSPORT) {
            pageVehicle(x);
            return;
        }
        SpecValidator.Ranges r = SpecValidator.rangesFor(model.type);
        section("Габариты");
        pair(half(false, "Ширина", r.minWidth(), r.maxWidth(), model.width, v -> { model.width = v; recompute(); }),
                half(true, "Глубина", r.minDepth(), r.maxDepth(), model.depth, v -> { model.depth = v; recompute(); }));
        pair(half(false, "Этажи", r.minFloors(), r.maxFloors(), model.floors, v -> { model.floors = v; recompute(); }),
                half(true, "Этаж, блоков", r.minFloorHeight(), r.maxFloorHeight(), model.floorHeight,
                        v -> { model.floorHeight = v; recompute(); }));
        if (model.type != BuildingType.COMPLEX) {
            row(slider("Толщина стен", 1, 3, model.wallThickness, v -> { model.wallThickness = v; recompute(); }));
        }
        section("Крыша");
        row(choice("Крыша", SpecValidator.roofsFor(model.type), model.roof, (m, v) -> m.roof = v));
        if (model.roof != dev.anti.config.RoofShape.FLAT && SpecValidator.pitchesFor(model.type).length > 1) {
            row(choice("Уклон крыши", SpecValidator.pitchesFor(model.type), model.roofPitch, (m, v) -> m.roofPitch = v));
        }
        row(slider("Свес крыши", 0, r.maxOverhang(), model.roofOverhang, v -> { model.roofOverhang = v; recompute(); }));
        section("Форма плана");
        row(choice("Форма", SpecValidator.shapesFor(model.type), model.shape, (m, v) -> m.shape = v));
        if (model.shape.isLetter()) {
            row(slider("Внутр. отступ (0 = авто)", 0, 40, model.inset, v -> { model.inset = v; recompute(); }));
        }
        if (model.type != BuildingType.PRIVATE_HOUSE && model.type != BuildingType.COMPLEX) {
            row(choice("Углы", CornerStyle.values(), model.cornerStyle, (m, v) -> m.cornerStyle = v));
            if (model.cornerStyle != CornerStyle.STRAIGHT) {
                row(choice("Какие углы", CornerSet.values(), CornerSet.of(model.cornerMask), (m, v) -> m.cornerMask = v.mask()));
                row(slider("Радиус угла", 1, 8, model.cornerRadius, v -> { model.cornerRadius = v; recompute(); }));
            }
        }
    }

    private void pageFacade(int x) {
        if (model.type == BuildingType.INFRASTRUCTURE) {
            pageSidewalk(x);
            return;
        }
        if (model.type == BuildingType.TRANSPORT) {
            pageVehicleColor(x);
            return;
        }
        section("Облицовка и окна");
        row(choice("Облицовка", SpecValidator.facadesFor(model.type), model.facade, (m, v) -> m.facade = v));
        row(choice("Окна", WindowGlass.values(), model.windowGlass, (m, v) -> m.windowGlass = v));
        if (model.type == BuildingType.PANEL_BLOCK) {
            row(choice("Торцы", EndWall.values(), model.endWall, (m, v) -> m.endWall = v));
        }
        row(choice("Кондиционеры", ElementDensity.values(), model.ac, (m, v) -> m.ac = v));
        row(check("Освещение: фонари в комнатах, свет в подъездах и у окон", model.lighting, v -> {
            model.lighting = v;
            recompute();
        }));
        if (model.type == BuildingType.PRIVATE_HOUSE || model.type == BuildingType.PANEL_BLOCK || model.type == BuildingType.MODERN_TOWER) {
            row(slider("Достроенность, % (100 — готов)", 1, 100, model.built, v -> { model.built = v; recompute(); }));
        }
        if (model.type == BuildingType.COMPLEX) {
            return; // у комплексов балконов и декора нет
        }
        section("Балконы и декор");
        row(choice("Балконы", new BalconyPattern[] {BalconyPattern.NONE, BalconyPattern.ALL, BalconyPattern.CHECKER,
                BalconyPattern.COLUMNS, BalconyPattern.ROWS}, model.balconies, (m, v) -> m.balconies = v));
        pair(half(false, "Шанс, %", 0, 100, model.balconyChance, v -> { model.balconyChance = v; recompute(); }),
                half(true, "Вынос", 2, 3, model.balconyDepth, v -> { model.balconyDepth = v; recompute(); }));
        row(choice("Декор", DecorStyle.values(), model.decor, (m, v) -> m.decor = v));
    }

    private void pageMaterials(int x) {
        if (model.type == BuildingType.INFRASTRUCTURE) {
            pageInfraMaterials(x);
            return;
        }
        if (model.type == BuildingType.TRANSPORT) {
            pageVehicleColor(x); // сохранённая страница «Материалы» от другого типа
            return;
        }
        if (PaletteStore.get(model.paletteId).isEmpty()) {
            model.paletteId = Palette.defaults().id();
        }
        String name = PaletteStore.get(model.paletteId).map(Palette::name).orElse(model.paletteId);
        section("Палитра");
        row(ThemedButton.builder(dev.anti.lang.Lang.lit("Палитра: " + name + "  ▾"),
                        b -> minecraft.gui.setScreen(new PalettePickerScreen(this, model.paletteId, this::useAfterSave)))
                .bounds(10, 0, PANEL_W, 20).build());
        if (model.buildingStyle == BuildingStyle.TOWNHOUSES) {
            row(check("Палитра на каждый подъезд", model.mixSections, v -> {
                model.mixSections = v;
                recompute();
            }));
        }
        row(ThemedButton.builder(dev.anti.lang.Lang.lit("Обновить список палитр"), b -> {
            PaletteStore.reload();
            recompute();
            rebuildLayout();
        }).bounds(10, 0, PANEL_W, 20).build());
        generation();
    }

    private List<String> paletteIds() {
        return PaletteStore.all().stream().map(Palette::id).toList();
    }

    /**
     * Кнопка «подпись: значение ▾» на строке панели: открывает круговое меню вариантов с картинками. set меняет параметр
     * модели: у меню — по выбору, у копии — для картинки варианта.
     */
    private <E extends Enum<E>> ThemedButton choice(String label, E[] values, E current, BiConsumer<MenuModel, E> set) {
        return choiceAt(10, 0, PANEL_W, label, values, current, v -> set.accept(model, v), set);
    }

    /** То же без картинок (вариант на доме не виден: вариативность, рельеф) — в круге только названия. */
    private <E extends Enum<E>> ThemedButton choiceText(String label, E[] values, E current, Consumer<E> apply) {
        return choiceAt(10, 0, PANEL_W, label, values, current, apply, null);
    }

    private <E extends Enum<E>> ThemedButton choiceAt(int x, int y, int w, String label, E[] values, E current, Consumer<E> apply,
                                                      BiConsumer<MenuModel, E> preview) {
        E shown = Arrays.asList(values).contains(current) ? current : values[0];
        return ThemedButton.builder(dev.anti.lang.Lang.lit(label + ": " + MenuLabels.of(shown) + "  ▾"),
                b -> openRadial(label, values, shown, apply, preview)).bounds(x, y, w, 20).build();
    }

    /** Картинки вариантов по ключу (параметры меню, колесо, вариант, размер): повторно не строятся. */
    private static final Map<String, int[]> THUMBS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Круговое меню вариантов по центру экрана; у каждого — картинка: дом с этим вариантом (строится в фоне на копии
     * параметров меню) и название под ней. Выбор применяется сразу.
     */
    private <E extends Enum<E>> void openRadial(String title, E[] values, E current, Consumer<E> apply, BiConsumer<MenuModel, E> preview) {
        closeRadial();
        if (THUMBS.size() > 400) {
            THUMBS.clear();
        }
        MenuModel snapshot = model.copy();
        int available = availableHeight();
        List<String> palettes = paletteIds();
        int[] baseColors = baseColors();
        // картинки всегда цветами мода и без интерьеров: так они строятся быстро
        String base = model.commandText(true) + "|" + title + "|";
        // у крыш камера выше: на картинке видна сама крыша
        double pitch = title.equals("Крыша") ? 45 : 28;
        List<RadialMenu.Option> options = new ArrayList<>();
        for (E v : values) {
            IntFunction<int[]> picture = preview == null ? null : px -> THUMBS.computeIfAbsent(base + v.name() + "|" + px, k -> {
                MenuModel m = snapshot.copy();
                m.shellOnly = true;
                preview.accept(m, v);
                MenuModel.Evaluation e = m.evaluate(available, palettes);
                if (e.plan() == null) {
                    return null;
                }
                VoxelRenderer r = VoxelRenderer.of(e.plan());
                return r.render(px, px, 35, pitch, 1.1, withLiterals(baseColors, r), null, VoxelRenderer.Style.PLAIN);
            });
            options.add(new RadialMenu.Option(MenuLabels.of(v), picture));
        }
        radial = new RadialMenu(title, options, Arrays.asList(values).indexOf(current), width, height, i -> {
            apply.accept(values[i]);
            recompute();
            dirty3d = true;
            rebuildLayout();
        });
    }

    private void closeRadial() {
        if (radial != null && minecraft != null) {
            radial.close(minecraft);
        }
        radial = null;
    }

    @Override
    public void removed() {
        savedUi.page = page;
        savedUi.previewMode = previewMode.ordinal();
        savedUi.yaw = yaw;
        savedUi.pitch = pitch;
        savedUi.zoom = zoom;
        savedUi.autoRotate = autoRotate;
        MenuPreferences.save(model, savedUi);
        if (minecraft != null) {
            preview3D.close(minecraft);
        }
        closeRadial();
    }

    // ---------- логика ----------

    private int availableHeight() {
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            return 256;
        }
        // getHeight()/getMinY() дают ту же исключительнюю верхнюю границу, что getTopY() в 1.21.1.
        return minecraft.level.getMinY() + minecraft.level.getHeight() - (minecraft.player.getBlockY() - 2);
    }

    /** Пересчёт в фоне: устаревшие снимки планера отбрасываются, поэтому перетаскивание ползунка не копит работу. */
    private void recompute() {
        MenuModel snapshot = model.copy();
        int available = availableHeight();
        List<String> palettes = List.copyOf(paletteIds());
        long stamp = epoch.incrementAndGet();
        queuedStamp = stamp;
        PLANNER.execute(() -> {
            if (stamp != epoch.get()) {
                return; // пока задача ждала очереди, параметры снова изменились
            }
            MenuModel.Evaluation result = snapshot.evaluate(available, palettes);
            VoxelRenderer built = result.plan() == null ? null : VoxelRenderer.of(result.plan());
            readyPlan = new Plan(stamp, result, built);
        });
    }

    /** Тот же пересчёт, но сразу: при открытии экрана, чтобы панель не рисовалась без сводки. */
    private void recomputeNow() {
        long stamp = epoch.incrementAndGet();
        MenuModel.Evaluation result = model.evaluate(availableHeight(), paletteIds());
        evaluation = result;
        renderer = result.plan() == null ? null : VoxelRenderer.of(result.plan());
        dirty3d = true;
        appliedStamp = queuedStamp = stamp;
    }

    /** Забирает готовый план из фонового потока; устаревший выбрасывается. */
    private void collectPlan() {
        Plan ready = readyPlan;
        if (ready != null && ready.stamp() == epoch.get()) {
            readyPlan = null;
            evaluation = ready.evaluation();
            renderer = ready.renderer();
            appliedStamp = ready.stamp();
            dirty3d = true;
        }
    }

    /**
     * План, соответствующий текущим параметрам: действие (построить, обновить схему, экспорт) не должен
     * строить то, что экран показывал до последнего движения ползунка.
     */
    private void ensureCurrentPlan() {
        collectPlan();
        if (appliedStamp != queuedStamp) {
            recomputeNow();
        }
    }

    /** Цвета ролей из блоков выбранной палитры (цвет блока на карте); прозрачные блоки (стекло) остаются условными. */
    private void refreshPaletteColors() {
        cachedColors = null;
        paletteColors.clear();
        PaletteStore.get(model.paletteId).map(p -> model.type == BuildingType.PRIVATE_HOUSE && model.houseStyle == HouseStyle.IZBA
                ? WoodenPalette.of(p) : p).ifPresent(palette -> {
            for (Role role : Role.values()) {
                if (role == Role.AIR) {
                    continue;
                }
                Identifier identifier = Identifier.tryParse(palette.candidateBlocks(role).iterator().next());
                if (identifier == null) {
                    continue;
                }
                BuiltInRegistries.BLOCK.getOptional(identifier).ifPresent(block -> {
                    int rgb = block.defaultMapColor().col;
                    if (rgb != 0) {
                        paletteColors.put(role, rgb);
                    }
                });
            }
        });
        // Прокрутке панели и перестройке подписей план не нужен: он уже пересчитан вызывающим кодом.
        if (!layoutOnlyRebuild) {
            recompute();
        }
    }

    private int[] roleColors() {
        if (cachedColors == null || cachedColorsRenderer != renderer || !model.paletteId.equals(cachedColorsPalette)) {
            cachedColors = withLiterals(baseColors(), renderer);
            cachedColorsRenderer = renderer;
            cachedColorsPalette = model.paletteId;
        }
        return cachedColors;
    }

    /** Пиксели спрайтов выбранной палитры; переснимаются с атласа только когда сменились они сами или блоки образцов. */
    private int[][] previewTextures() {
        if (previewMode != PreviewMode.MINECRAFT) {
            return null;
        }
        List<String> literals = renderer == null ? List.of() : List.copyOf(renderer.literals());
        if (cachedTextures == null || !model.paletteId.equals(cachedTexturesPalette)
                || !cachedTexturesLiterals.equals(literals)) {
            int[][] roles = BlockTextures.load(minecraft, PaletteStore.get(model.paletteId).orElse(null));
            cachedTexturesLiterals = literals;
            cachedTexturesPalette = model.paletteId;
            cachedTextures = BlockTextures.withLiterals(minecraft, roles, literals);
        }
        return cachedTextures;
    }

    /** Цвета ролей из блоков палитры (без точных блоков образцов). */
    private int[] baseColors() {
        int[] colors = VoxelRenderer.defaultColors();
        for (Map.Entry<Role, Integer> e : paletteColors.entrySet()) {
            colors[e.getKey().ordinal()] = 0xFF000000 | e.getValue();
        }
        return colors;
    }

    /** Цвета ролей и за ними — условные цвета точных блоков плана (дорога, фонари, светофоры). */
    private static int[] withLiterals(int[] base, VoxelRenderer r) {
        if (r == null || r.literals().isEmpty()) {
            return base;
        }
        int[] colors = java.util.Arrays.copyOf(base, base.length + r.literals().size());
        for (int i = 0; i < r.literals().size(); i++) {
            colors[base.length + i] = VoxelRenderer.literalColor(r.literals().get(i));
        }
        return colors;
    }

    private boolean hasPermission() {
        return minecraft != null && minecraft.player != null
                && minecraft.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    /** Меню не отпускает некорректную схему: причины перечислены в самом меню, в чате — только знак. */
    private void refuseInChat() {
        minecraft.player.sendSystemMessage(Chat.warn("такое строить нельзя — причины в сообщениях меню"));
    }

    private void send(boolean build) {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        ensureCurrentPlan();
        if (build && !evaluation.buildable()) {
            refuseInChat();
            return;
        }
        if (build) {
            // дом сначала встаёт голограммой: двигается стрелками, строится по Enter; прежние схемы остаются
            Holograms.add(minecraft, model.commandText(true), evaluation.plan(), evaluation.validation().spec().terrain());
            onClose();
            return;
        }
        minecraft.player.connection.sendCommand(model.commandText(false));
    }

    /** Активная голограмма получает параметры меню и остаётся на месте. */
    private void updateHologram() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        ensureCurrentPlan();
        if (!evaluation.buildable()) {
            refuseInChat();
            return;
        }
        Holograms.update(minecraft, model.commandText(true), evaluation.plan(), evaluation.validation().spec().terrain());
        onClose();
    }

    /** Сохраняет здание из предпросмотра в файл схемы (папка schematics игры); путь к файлу пишется в чат. */
    private void export() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        ensureCurrentPlan();
        if (!evaluation.buildable()) {
            refuseInChat();
            return;
        }
        minecraft.player.connection.sendCommand(model.commandText("export"));
        onClose();
    }

    /** «В библиотеку»: снимает превью текущего дома (ракурс по умолчанию, цвета палитры) и спрашивает название. */
    private void saveToLibrary() {
        if (minecraft == null) {
            return;
        }
        ensureCurrentPlan();
        PresetStore.Thumbnail thumbnail = null;
        if (renderer != null) {
            int[] pixels = new int[HouseLibrary.THUMB_W * HouseLibrary.THUMB_H];
            renderer.renderInto(pixels, HouseLibrary.THUMB_W, HouseLibrary.THUMB_H, 30, 25, 1.0, roleColors(),
                    previewTextures(), new VoxelRenderer.Style(true, false));
            thumbnail = new PresetStore.Thumbnail(HouseLibrary.THUMB_W, HouseLibrary.THUMB_H, pixels);
        }
        minecraft.gui.setScreen(new SaveHouseScreen(this, model, thumbnail));
    }

    private void repaint() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        minecraft.player.connection.sendCommand("anti repaint " + model.paletteArgument());
        onClose();
    }

    // ---------- предпросмотр: границы, мышь ----------

    private int previewLeft() {
        return PANEL_W + 24;
    }

    private int previewTop() {
        return 24;
    }

    private int previewRight() {
        return width - 10;
    }

    private int previewBottom() {
        return height - 6;
    }

    private boolean inPreview(double mx, double my) {
        return mx >= previewLeft() && mx < previewRight() && my >= previewTop() && my < previewBottom();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (radial != null) {
            RadialMenu menu = radial;
            radial = null;
            if (event.button() == ScrollList.PRIMARY_BUTTON) {
                menu.click(event.x(), event.y());
            }
            if (minecraft != null) {
                menu.close(minecraft);
            }
            return true;
        }
        if (renderer != null && event.button() == ScrollList.PRIMARY_BUTTON && inPreview(event.x(), event.y())) {
            draggingPreview = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (radial != null && event.isEscape()) {
            closeRadial();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (radial != null) {
            return true;
        }
        if (draggingPreview) {
            yaw += DRAG_X_SIGN * deltaX * 0.6;
            pitch = VoxelRenderer.clampPitch(pitch + deltaY * 0.5);
            dirty3d = true;
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingPreview = false;
        return super.mouseReleased(event);
    }

    /**
     * Разворот колеса применяется один раз на границе экрана (см. {@link ScrollList#WHEEL_INVERTED}):
     * и для своих областей (зум, свои списки), и для ванильных виджетов в super, иначе в одном окне
     * дропдауны и прокрутка крутятся в разные стороны.
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double amount = ScrollList.wheelAmount(verticalAmount);
        if (radial != null) {
            return true;
        }
        if (mouseX < PANEL_W + 16 && mouseY >= CONTENT_TOP && mouseY < contentBottom() && maxScroll() > 0) {
            int next = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(amount * 24)));
            if (next != scroll) {
                scroll = next;
                rebuildLayout();
            }
            return true;
        }
        if (renderer != null && inPreview(mouseX, mouseY)) {
            zoom = VoxelRenderer.clampZoom(zoom * (1.0 + 0.12 * amount));
            dirty3d = true;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (autoRotate && renderer != null && ++tickCounter % 2 == 0) {
            yaw += 5;
            dirty3d = true;
        }
    }

    // ---------- отрисовка ----------

    /** {@code delta} в 26.3 — не остаток тика, а интервал кадра в тиках ({@code Gui.java:177} ->
     * {@code DeltaTracker#getGameTimeDeltaTicks()}); для интерполяций нужен другой метод
     * ({@code getGameTimeDeltaPartialTick}), поэтому delta здесь не используется. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        collectPlan();
        Theme.background(ctx, width, height);
        Theme.panel(ctx, 4, 2, PANEL_W + 16, height - 2);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        drawPanelDecor(ctx);
        draw3d(ctx);
        if (radial != null) {
            ctx.fill(0, 0, width, height, 0x90080412);
            radial.render(ctx, font, mouseX, mouseY);
        }
    }

    /** Заголовки секций, разделитель над кнопками действий и полоса прокрутки панели. */
    private void drawPanelDecor(GuiGraphicsExtractor ctx) {
        for (Header h : headers) {
            int y = CONTENT_TOP + h.y() - scroll;
            if (y < CONTENT_TOP || y + 10 > contentBottom()) {
                continue;
            }
            ctx.text(font, dev.anti.lang.Lang.tr(h.text()).toUpperCase(java.util.Locale.ROOT), 12, y + 3, Theme.ACCENT, false);
            int lx = 16 + font.width(dev.anti.lang.Lang.tr(h.text()).toUpperCase(java.util.Locale.ROOT));
            ctx.fill(lx, y + 7, 10 + PANEL_W, y + 8, 0x604A2D85);
        }
        ctx.fill(10, CONTENT_TOP - 2, 10 + PANEL_W, CONTENT_TOP - 1, 0x804A2D85);
        ctx.fill(10, contentBottom() + 1, 10 + PANEL_W, contentBottom() + 2, 0x804A2D85);
        if (maxScroll() > 0) {
            int viewH = contentBottom() - CONTENT_TOP;
            int barH = Math.max(12, viewH * viewH / Math.max(1, contentHeight));
            int barY = CONTENT_TOP + (int) ((long) (viewH - barH) * scroll / maxScroll());
            ctx.fill(PANEL_W + 12, barY, PANEL_W + 14, barY + barH, Theme.ACCENT);
        }
    }

    private void draw3d(GuiGraphicsExtractor ctx) {
        int left = previewLeft();
        int top = previewTop();
        int right = previewRight();
        int bottom = previewBottom();
        // окно предпросмотра — кусочек ночного неба: дом стоит на столе посреди звёзд
        ctx.fillGradient(left, top, right, bottom, 0xFF0C0618, 0xFF22103F);
        Theme.stars(ctx, left, top, right, bottom, 90);
        ctx.outline(left, top, right - left, bottom - top, Theme.PANEL_BORDER);
        if (renderer == null) {
            ctx.text(font, dev.anti.lang.Lang.lit("Предпросмотр недоступен"), left + 6, top + 6, 0xFFFF8080, false);
            drawSummary(ctx);
            return;
        }
        // Картинка считается на процессоре и вне потока интерфейса. Разрешение берётся 1:1 к области
        // предпросмотра (без растягивания — иначе текстура крупнее пикселя и превью выглядит «пиксельным»),
        // но число лучей ограничивается сверху, чтобы очень большое окно не подвешивало кадр; при нехватке
        // бюджета считаем по 2+ пикселя.
        int areaW = right - left;
        int areaH = bottom - top;
        int[] size = previewSize(areaW, areaH);
        int texW = size[0];
        int texH = size[1];
        // Пиксели спрайтов пересобираются при перезагрузке ресурсов (F3+A, смена ресур-пака):
        // TextureAtlas#clearTextureData закрывает спрайты прошлого поколения. Метка новой эпохи —
        // экземпляр BlockStateModelSet: ModelManager#apply создаёт его заново на каждую перезагрузку
        // (ModelManager.java:245), сам ResourceManager при этом не подменяется.
        if (minecraft.getModelManager().getBlockStateModelSet() != bakedModelSet) {
            bakedModelSet = minecraft.getModelManager().getBlockStateModelSet();
            cachedTextures = null;
            dirty3d = true;
        }
        Frame done = readyFrame;
        if (done != null) {
            readyFrame = null;
            inflight = null;
            preview3D.update(minecraft, done.shot().width(), done.shot().height(), done.pixels());
        }
        if (inflight == null && (dirty3d || !preview3D.ready() || !preview3D.hasSize(texW, texH))) {
            Shot shot = new Shot(renderer, roleColors(), previewTextures(),
                    new VoxelRenderer.Style(true, previewMode == PreviewMode.HOLOGRAM),
                    yaw, pitch, zoom, texW, texH);
            inflight = new Frame(shotBuffer(texW * texH), shot);
            Frame job = inflight;
            PAINTER.execute(() -> {
                Shot s = job.shot();
                s.renderer().renderInto(job.pixels(), s.width(), s.height(), s.yaw(), s.pitch(), s.zoom(),
                        s.colors(), s.textures(), s.style());
                readyFrame = job;
            });
            dirty3d = false;
        }
        preview3D.draw(ctx, left, top, areaW, areaH);
        ctx.text(font, dev.anti.lang.Lang.lit("Тяните мышью — стол крутится, колесо — масштаб"), left + 4, top + 4, Theme.TEXT_DIM, false);
        drawSummary(ctx);
    }

    /** Буфер под новый кадр по кругу: интерфейс поднимает на видеокарту один, рабочий поток пишет другой. */
    private int[] shotBuffer(int pixels) {
        boolean first = nextFrameIsA;
        nextFrameIsA = !first;
        int[] buffer = first ? frameA : frameB;
        if (buffer.length < pixels) {
            buffer = new int[pixels];
            if (first) {
                frameA = buffer;
            } else {
                frameB = buffer;
            }
        }
        return buffer;
    }

    /**
     * Размер картинки предпросмотра в пикселях: 1:1 к области, пока укладываемся в
     * {@link #PREVIEW_PIXEL_BUDGET} лучей; дальше шаг увеличивается (кадр считается по 2, 3, … пикселя)
     * и картинка растягивается на область — это апскейл, а не потеря разрешения по горизонтали.
     * Возвращает {texW, texH}; texW/texH не превышают areaW/areaH, то есть текстура никогда не крупнее
     * пикселя экрана.
     */
    static int[] previewSize(int areaW, int areaH) {
        int texel = 1;
        while ((long) (areaW / texel) * (areaH / texel) > PREVIEW_PIXEL_BUDGET
                && areaW / texel > 32 && areaH / texel > 32) {
            texel++;
        }
        return new int[]{Math.max(32, areaW / texel), Math.max(32, areaH / texel)};
    }

    /** Сводка поверх нижней части предпросмотра: снизу вверх, на тёмной подложке. */
    private void drawSummary(GuiGraphicsExtractor ctx) {
        int left = previewLeft();
        int max = previewRight() - left - 8;
        List<String> lines = new ArrayList<>(evaluation.lines());
        if (!hasPermission()) {
            lines.add("Внимание: для постройки нужны права оператора (читы).");
        }
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (String line : lines) {
            int color = line.startsWith("Ошибка") ? 0xFFFF6060
                    : (line.startsWith("Исправлено") || line.startsWith("Внимание")) ? 0xFFFFD060 : 0xFFFFFFFF;
            for (FormattedCharSequence part : font.split(dev.anti.lang.Lang.lit(line), max)) {
                if (wrapped.size() >= 8) {
                    break;
                }
                wrapped.add(part);
                colors.add(color);
            }
        }
        if (wrapped.isEmpty()) {
            return;
        }
        int boxTop = previewBottom() - 6 - wrapped.size() * 10;
        ctx.fill(left, boxTop - 2, previewRight(), previewBottom(), 0x99000000);
        int y = boxTop + 1;
        for (int i = 0; i < wrapped.size(); i++) {
            ctx.text(font, wrapped.get(i), left + 4, y, colors.get(i), false);
            y += 10;
        }
    }

    /** Флажок «квадратик с галочкой» вместо кнопки-переключателя. */
    static final class Check extends AbstractWidget {
        private boolean checked;
        private final Consumer<Boolean> onChange;

        Check(int x, int y, int w, int h, String label, boolean checked, Consumer<Boolean> onChange) {
            super(x, y, w, h, dev.anti.lang.Lang.lit(label));
            this.checked = checked;
            this.onChange = onChange;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            checked = !checked;
            onChange.accept(checked);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            int box = Math.min(getHeight(), 14);
            int bx = getX();
            int by = getY() + (getHeight() - box) / 2;
            int border = isHoveredOrFocused() ? Theme.ACCENT_LIGHT : 0xFF6A4AB0;
            ctx.fill(bx, by, bx + box, by + box, border);
            ctx.fill(bx + 1, by + 1, bx + box - 1, by + box - 1, checked ? 0xFF3A2270 : 0xFF140B26);
            if (checked) {
                // галочка из двух отрезков пикселей
                int c = 0xFFD9C2FF;
                ctx.fill(bx + 3, by + 7, bx + 5, by + 9, c);
                ctx.fill(bx + 5, by + 9, bx + 7, by + 11, c);
                ctx.fill(bx + 7, by + 7, bx + 9, by + 9, c);
                ctx.fill(bx + 9, by + 5, bx + 11, by + 7, c);
            }
            var font = net.minecraft.client.Minecraft.getInstance().font;
            ctx.text(font, getMessage(), bx + box + 5, by + (box - 8) / 2 + 1, Theme.TEXT, false);
        }
    }

    /** Ползунок с целым значением. */
    static final class IntSlider extends AbstractSliderButton {
        private final int min;
        private final int max;
        private final String label;
        private final IntConsumer onChange;

        IntSlider(int x, int y, int w, int h, String label, int min, int max, int value, IntConsumer onChange) {
            super(x, y, w, h, Component.empty(), max == min ? 0.0 : (value - min) / (double) (max - min));
            this.min = min;
            this.max = max;
            this.label = label;
            this.onChange = onChange;
            updateMessage();
        }

        private int current() {
            return min + (int) Math.round(value * (max - min));
        }

        @Override
        protected void updateMessage() {
            setMessage(dev.anti.lang.Lang.lit(label + ": " + current()));
        }

        /** Ползунок темы: дорожка как кнопка, заполненная часть — фиолетовая, ручка — светлая полоска. */
        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            Theme.button(ctx, x, y, w, h, isHoveredOrFocused(), false, active);
            int fill = x + 1 + (int) Math.round(value * (w - 2));
            ctx.fillGradient(x + 1, y + 1, fill, y + h - 1, 0xC07B4FD0, 0xC05A35A8);
            int hx = Math.max(x + 1, Math.min(x + w - 5, fill - 2));
            ctx.fill(hx, y + 1, hx + 4, y + h - 1, Theme.ACCENT_LIGHT);
            Theme.label(ctx, getMessage(), x, y, w, h, Theme.textColor(active, false));
        }

        @Override
        protected void applyValue() {
            onChange.accept(current());
        }
    }

    /**
     * Поле seed. В 26.3 у EditBox нет setTextPredicate, поэтому фильтр символов сделан переопределением
     * insertText: вставка, содержащая символ вне [0-9a-fA-F], отклоняется целиком — как это делала
     * регулярка [0-9a-fA-F]{0,6}; длину ограничивает setMaxLength(6).
     */
    private static final class SeedField extends EditBox {
        SeedField(Font font, int x, int y, int w, int h, Component narration) {
            super(font, x, y, w, h, narration);
        }

        @Override
        public void insertText(String input) {
            if (BuilderScreen.isHexSeed(input)) {
                super.insertText(input);
            }
        }
    }
}
