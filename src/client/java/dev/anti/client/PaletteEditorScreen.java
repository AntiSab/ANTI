package dev.anti.client;

import dev.anti.build.BlockResolver;
import dev.anti.build.PaletteStore;
import dev.anti.core.Role;
import dev.anti.materials.Palette;
import dev.anti.menu.RoleLabels;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Редактор палитры прямо в игре: слева роли (стены, крыша, окна и т.д.), справа поиск блоков, подходящих выбранной
 * роли (для ступеней только ступени, для двери только двери). Блок можно взять из руки. «Сохранить» записывает
 * файл config/anti/palettes/&lt;id&gt;.json и выбирает палитру там, откуда открыт выбор (меню строителя, квартал).
 */
final class PaletteEditorScreen extends Screen {
    private final Screen back;
    /** Куда вернуться после сохранения и что сделать с id новой палитры (выбрать её в меню). */
    private final Screen done;
    private final java.util.function.Consumer<String> afterSave;
    private final Palette base;
    private final boolean existing;
    private final Map<Role, String> blocks = new EnumMap<>(Role.class);
    private final Map<Role, List<Palette.WeightedBlock>> variants = new EnumMap<>(Role.class);
    private final Map<Role, List<BlockIcons.Entry>> cache = new EnumMap<>(Role.class);
    private final List<Role> roles = RoleLabels.editable();
    private int roleIndex;
    private String idText;
    private String nameText;
    private String searchText = "";
    private EditBox idField;
    private EditBox nameField;
    private EditBox searchField;
    private ScrollList<Role> roleList;
    private ScrollList<BlockIcons.Entry> blockList;
    private String status = "";
    private int statusColor = 0xFFFFFFFF;

    PaletteEditorScreen(Screen back, Screen done, java.util.function.Consumer<String> afterSave, Palette base, boolean existing) {
        super(dev.anti.lang.Lang.lit("Редактор палитры"));
        this.back = back;
        this.done = done;
        this.afterSave = afterSave;
        this.base = base;
        this.existing = existing;
        for (Role role : roles) {
            blocks.put(role, base.candidateBlocks(role).iterator().next());
        }
        variants.putAll(base.variants());
        idText = existing ? base.id() : "";
        nameText = existing ? base.name() : "";
    }

    private Role selectedRole() {
        return roles.get(roleIndex);
    }

    @Override
    protected void init() {
        int right = width - 10;
        idField = new EditBox(font, 30, 8, 100, 16, dev.anti.lang.Lang.lit("id")) {
            @Override
            public void insertText(String input) {
                if (input.matches("[a-z0-9_-]*")) {
                    super.insertText(input);
                }
            }
        };
        idField.setMaxLength(40);
        idField.setHint(dev.anti.lang.Lang.lit("my_palette"));
        idField.setValue(idText);
        // setResponder ставим после setValue и синхронизируем модель из поля: в 26.3 EditBox#setValue
        // отдаёт ресponderу ИСХОДНУЮ строку, а не обрезанную до maxLength (EditBox.java:100-109),
        // поэтому без этого в модель уходит длиннее, чем показано в поле.
        idField.setResponder(t -> idText = t);
        idText = idField.getValue();

        nameField = new EditBox(font, 170, 8, Math.max(60, right - 170), 16, dev.anti.lang.Lang.lit("name"));
        nameField.setMaxLength(40);
        nameField.setValue(nameText);
        nameField.setResponder(t -> nameText = t);
        nameText = nameField.getValue();
        addRenderableWidget(nameField);

        int listTop = 50;
        int listBottom = height - 52;
        int leftW = 190;
        roleList = new ScrollList<>(22, this::drawRole);
        roleList.setBounds(10, listTop, leftW, listBottom - listTop);
        roleList.setItems(roles);
        roleList.selected = roleIndex;

        int rx = 10 + leftW + 8;
        searchField = new EditBox(font, rx + 40, 28, Math.max(60, right - rx - 40), 16, dev.anti.lang.Lang.lit("search"));
        searchField.setMaxLength(40);
        searchField.setValue(searchText);
        searchField.setHint(dev.anti.lang.Lang.lit("поиск блока"));
        searchField.setResponder(t -> {
            searchText = t;
            refreshBlocks();
        });
        searchText = searchField.getValue();
        addRenderableWidget(searchField);
        blockList = new ScrollList<>(22, this::drawBlock);
        blockList.setBounds(rx, listTop, right - rx, listBottom - listTop);
        refreshBlocks();

        int by = height - 26;
        int bw = (width - 20 - 18) / 4;
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Блок из руки"), b -> fromHand())
                .bounds(10, by, bw, 20).build());
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Сбросить роль"), b -> resetRole())
                .bounds(10 + (bw + 6), by, bw, 20).build());
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Сохранить"), b -> save())
                .bounds(10 + 2 * (bw + 6), by, bw, 20).build());
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Отмена"), b -> onClose())
                .bounds(10 + 3 * (bw + 6), by, bw, 20).build());
    }

    // ---------- списки ----------

    private void refreshBlocks() {
        Role role = selectedRole();
        List<BlockIcons.Entry> all = cache.computeIfAbsent(role, r -> {
            List<BlockIcons.Entry> list = new ArrayList<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                if (block != Blocks.AIR && BlockResolver.isCompatible(r, block.defaultBlockState())) {
                    list.add(BlockIcons.Entry.of(block));
                }
            }
            list.sort(Comparator.comparing(BlockIcons.Entry::id));
            return list;
        });
        String query = searchText.trim().toLowerCase();
        List<BlockIcons.Entry> shown = new ArrayList<>();
        for (BlockIcons.Entry entry : all) {
            if (query.isEmpty() || entry.id().contains(query) || entry.lowerName().contains(query)) {
                shown.add(entry);
            }
        }
        blockList.setItems(shown);
        blockList.selected = -1;
    }

    private void drawRole(GuiGraphicsExtractor ctx, Font font, Role role, int x, int y, int w, int h,
                          boolean selected, boolean hovered, int mouseX, int mouseY) {
        if (selected) {
            ctx.fill(x, y, x + w, y + h, 0x664C7DFF);
        } else if (hovered) {
            ctx.fill(x, y, x + w, y + h, 0x33FFFFFF);
        }
        String id = blocks.getOrDefault(role, role.defaultBlockId());
        Optional<Block> block = BlockIcons.find(id);
        if (block.isPresent()) {
            BlockIcons.draw(ctx, BlockIcons.stackOf(block.get()), BlockIcons.mapColor(block.get()), x + 2, y + 3);
        } else {
            ctx.fill(x + 2, y + 3, x + 18, y + 19, 0xFF404040);
        }
        ctx.text(font, RoleLabels.of(role), x + 22, y + 3, 0xFFFFFFFF, false);
        ctx.text(font, shorten(font, id, w - 26), x + 22, y + 12, 0xFF909090, false);
    }

    private void drawBlock(GuiGraphicsExtractor ctx, Font font, BlockIcons.Entry entry, int x, int y, int w, int h,
                           boolean selected, boolean hovered, int mouseX, int mouseY) {
        if (selected) {
            ctx.fill(x, y, x + w, y + h, 0x664C7DFF);
        } else if (hovered) {
            ctx.fill(x, y, x + w, y + h, 0x33FFFFFF);
        }
        BlockIcons.draw(ctx, entry.stack(), entry.color(), x + 2, y + 3);
        ctx.text(font, shorten(font, entry.block().getName().getString(), w - 26), x + 22, y + 3, 0xFFFFFFFF, false);
        ctx.text(font, shorten(font, entry.id(), w - 26), x + 22, y + 12, 0xFF909090, false);
    }

    private static String shorten(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && font.width(cut + "…") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "…";
    }

    // ---------- действия ----------

    private void assign(String blockId) {
        Role role = selectedRole();
        blocks.put(role, blockId);
        variants.remove(role); // явный выбор заменяет случайные варианты роли
        status = RoleLabels.of(role) + " → " + blockId;
        statusColor = 0xFFA0FFA0;
    }

    private void fromHand() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        Block block = Block.byItem(minecraft.player.getMainHandItem().getItem());
        if (block == Blocks.AIR) {
            fail("В руке нет блока.");
        } else if (!BlockResolver.isCompatible(selectedRole(), block.defaultBlockState())) {
            fail("Блок из руки не подходит для роли «" + RoleLabels.of(selectedRole()) + "».");
        } else {
            assign(BlockIcons.idOf(block));
        }
    }

    private void resetRole() {
        Role role = selectedRole();
        blocks.put(role, role.defaultBlockId());
        variants.remove(role);
        status = RoleLabels.of(role) + ": возвращён стандартный блок " + role.defaultBlockId();
        statusColor = 0xFFFFFFFF;
    }

    private void fail(String message) {
        status = message;
        statusColor = 0xFFFF7070;
    }

    private void save() {
        String id = idText.trim();
        if (!Palette.PALETTE_ID.matcher(id).matches()) {
            fail("ID: строчные латинские буквы, цифры, «_» и «-» (до 40 символов).");
            return;
        }
        if (id.equals(Palette.defaults().id())) {
            fail("ID «default» занят встроенной палитрой, выберите другой.");
            return;
        }
        String name = nameText.isBlank() ? id : nameText.trim();
        Palette palette = new Palette(id, name, new EnumMap<>(blocks), variants, base.gradient());
        try {
            PaletteStore.save(palette);
        } catch (IOException e) {
            fail("Не удалось сохранить: " + e.getMessage());
            return;
        }
        afterSave.accept(id);
        minecraft.gui.setScreen(done);
    }

    // ---------- отрисовка и ввод ----------

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0xD0000000);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.text(font, dev.anti.lang.Lang.lit("ID"), 10, 12, 0xFFFFFFFF, false);
        ctx.text(font, dev.anti.lang.Lang.lit("Имя"), 142, 12, 0xFFFFFFFF, false);
        int rx = 10 + 190 + 8;
        ctx.text(font, dev.anti.lang.Lang.lit("Роли палитры"), 10, 32, 0xFFB0B0B0, false);
        ctx.text(font, dev.anti.lang.Lang.lit("Поиск:"), rx, 32, 0xFFFFFFFF, false);
        roleList.render(ctx, font, mouseX, mouseY);
        blockList.render(ctx, font, mouseX, mouseY);
        if (!status.isEmpty()) {
            ctx.text(font, dev.anti.lang.Lang.lit(status), 10, height - 40, statusColor, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (event.button() == ScrollList.PRIMARY_BUTTON) {
            if (roleList.mouseClicked(mouseX, mouseY)) {
                roleIndex = roleList.selected;
                refreshBlocks();
                return true;
            }
            if (blockList.mouseClicked(mouseX, mouseY)) {
                BlockIcons.Entry entry = blockList.selectedItem();
                if (entry != null) {
                    assign(entry.id());
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double amount = ScrollList.wheelAmount(verticalAmount);
        if (roleList.mouseScrolled(mouseX, mouseY, amount) || blockList.mouseScrolled(mouseX, mouseY, amount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, amount);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }
}
