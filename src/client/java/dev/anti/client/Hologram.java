package dev.anti.client;

import dev.anti.build.Placement;
import dev.anti.build.TerrainFit;
import dev.anti.config.Terrain;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Схема постройки, ещё не поставленная в мир: параметры из меню (команда для сервера и план), место и поворот.
 * Сервер строит по той же команде с at=….
 */
final class Hologram {
    /** Команда меню без места: «anti build тип ш г э опции». */
    final String command;
    final BuildingPlan plan;
    Terrain terrain;
    /** Для {@link Terrain#LEVEL} (дороги и перекрёстки квартала): подъём в полублоках от низкой координаты к высокой. */
    int ramp;
    /** Высота, на которую игрок поднял или опустил одиночный дом над уровнем, выбранным по рельефу (PgUp/PgDn). */
    private int lift;
    private Placement placement;
    private HologramMesh mesh;
    /** Коробка габаритов: при упрощённой детализации так рисуются неактивные схемы. */
    private HologramMesh outline;
    /** Уровень, по которому считалась посадка на рельеф (null — без посадки): с ним сетка пересчитывается при смене детализации. */
    private Level level;
    /** Наименьший и наибольший угол блоков плана в его координатах (без пустых отступов участка); считается один раз. */
    private Pos[] planBounds;

    Hologram(String command, BuildingPlan plan, Terrain terrain, Placement placement) {
        this.command = command;
        this.plan = plan;
        this.terrain = terrain;
        this.placement = placement;
    }


    /** Участок плана в мире: наименьший и наибольший угол. */
    Pos[] box() {
        Pos o = placement.origin(plan);
        return new Pos[] {o, new Pos(o.x() + placement.sizeX(plan) - 1, o.y() + plan.sizeY() - 1, o.z() + placement.sizeZ(plan) - 1)};
    }

    Placement placement() {
        return placement;
    }

    HologramMesh mesh() {
        return mesh;
    }

    HologramMesh outline() {
        return outline;
    }

    /** Одиночный дом «под рельеф»: уровень земли выбирается по склону под ним, а не по ногам игрока (части кварталов садятся по участкам). */
    boolean settles() {
        return terrain == Terrain.FIT && plan.steps();
    }

    /** Поднять (или опустить) дом над выбранным по рельефу уровнем; применится при пересчёте сетки. */
    void raise(int dy) {
        lift += dy;
    }

    /** Новое место: сетка пересчитывается сразу (с посадкой на рельеф — по блокам, видимым клиенту). */
    void place(Placement next, Level level) {
        placement = next;
        rebuild(level);
    }

    /** Сетка по текущей детализации: полная и упрощённая — по блокам с посадкой, габариты — только коробка (быстро). */
    void rebuild(Level level) {
        this.level = level;
        if (settles() && level != null) {
            placement = placement.settled(plan, TerrainFit.of(level)).moved(0, lift, 0);
        }
        outline = boxOutline();
        HologramDetail detail = HologramDetail.current();
        if (detail == HologramDetail.BOX) {
            mesh = outline;
            return;
        }
        TerrainFit.Probe probe = terrain.fits() && level != null ? TerrainFit.of(level) : null;
        List<BlockOp> ops = placement.fitted(plan, probe, terrain == Terrain.JOIN, terrain == Terrain.LEVEL ? ramp : null).ops();
        mesh = detail == HologramDetail.FULL ? HologramMesh.of(ops) : HologramMesh.of(ops, HologramDetail.cell(ops.size()));
    }

    /** Детализация сменилась: сетка заново, с той же посадкой, что была. */
    void redetail() {
        rebuild(level);
    }

    /** Коробка габаритов блоков плана в мире: по двум углам, без перебора блоков и без рельефа. */
    private HologramMesh boxOutline() {
        if (planBounds == null) {
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
            int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (BlockOp op : plan.ops()) {
                if (op.role() == Role.AIR) {
                    continue;
                }
                Pos p = op.pos();
                x0 = Math.min(x0, p.x());
                y0 = Math.min(y0, p.y());
                z0 = Math.min(z0, p.z());
                x1 = Math.max(x1, p.x());
                y1 = Math.max(y1, p.y());
                z1 = Math.max(z1, p.z());
            }
            planBounds = x0 > x1 ? new Pos[] {Pos.ORIGIN, new Pos(plan.sizeX() - 1, plan.sizeY() - 1, plan.sizeZ() - 1)}
                    : new Pos[] {new Pos(x0, y0, z0), new Pos(x1, y1, z1)};
        }
        Pos o = placement.origin(plan);
        Pos a = placement.rotation().toWorld(o, planBounds[0], plan.sizeX(), plan.sizeZ());
        Pos b = placement.rotation().toWorld(o, planBounds[1], plan.sizeX(), plan.sizeZ());
        return HologramMesh.outline(new Pos(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z())),
                new Pos(Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z())));
    }

    /** Та же голограмма с новыми параметрами из меню, на прежнем месте. */
    Hologram withParams(String nextCommand, BuildingPlan nextPlan, Terrain nextTerrain) {
        Hologram next = new Hologram(nextCommand, nextPlan, nextTerrain, placement);
        next.lift = lift;
        if (terrain == Terrain.LEVEL) {
            next.terrain = Terrain.LEVEL; // уровень квартала держится, пока часть правят из меню
            next.ramp = ramp;
        }
        return next;
    }

    /** Команда серверу с местом. */
    String buildCommand() {
        return command + (terrain == Terrain.LEVEL ? " terrain=level ramp=" + ramp : "") + " at=" + placement.text();
    }
}
