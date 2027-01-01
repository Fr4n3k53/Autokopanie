package pl.wyrobisko;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Kopie obszar wężykiem, pole po polu. Wszystko, co dotyka gry, idzie przez get()/run(). */
public class Miner {
    private static final class Stop extends RuntimeException {}

    private final Minecraft mc = Minecraft.getInstance();
    private final Object lock = new Object();
    private final Set<KeyMapping> held = ConcurrentHashMap.newKeySet();
    private volatile Thread thread;
    private volatile boolean stopping;
    private volatile long tick;
    public volatile boolean paused;
    public volatile String status = "";
    public volatile int done, total;

    // obszar ustalany przy starcie
    private BlockPos origin;
    private Direction forward, side;
    private int width, length, height;

    public boolean isRunning() { return thread != null; }

    public void toggle() { if (isRunning()) stop(); else start(); }

    public void togglePause() { if (isRunning()) paused = !paused; }

    public void stop() { stopping = true; }

    public void start() {
        if (isRunning() || mc.player == null) return;
        Config c = Wyrobisko.config;
        origin = feet(mc.player);
        forward = mc.player.getDirection();
        side = c.toLeft ? forward.getCounterClockWise() : forward.getClockWise();
        width = c.width;
        length = c.length;
        height = c.height;
        total = width * length;
        done = 0;
        stopping = paused = false;
        status = "Start";
        Thread t = new Thread(this::script, "wyrobisko");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    private boolean blocked() { return paused || mc.gui.screen() instanceof PanelScreen; }

    public void applyKeys() {
        if (isRunning()) held.forEach(k -> k.setDown(!blocked() && !stopping));
    }

    public void onTick() {
        if (mc.player == null) stopping = true;
        synchronized (lock) {
            if (!blocked()) tick++;
            lock.notifyAll();
        }
        if (isRunning() && Wyrobisko.config.outline && mc.level != null && tick % 10 == 0) outline();
    }

    /** Świecące kropki na krawędziach obszaru (widoczne tylko u Ciebie). */
    private void outline() {
        for (int a = 0; a <= length; a += 2) { dot(a, 0); dot(a, width); }
        for (int b = 0; b <= width; b += 2) { dot(0, b); dot(length, b); }
    }

    private void dot(int a, int b) {
        // narożnik pola startowego od strony tyłu i przeciwnej do rozszerzania
        double x = origin.getX() + 0.5 + forward.getStepX() * (a - 0.5) + side.getStepX() * (b - 0.5);
        double z = origin.getZ() + 0.5 + forward.getStepZ() * (a - 0.5) + side.getStepZ() * (b - 0.5);
        mc.level.addParticle(ParticleTypes.END_ROD, x, origin.getY() + 0.1, z, 0, 0, 0);
    }

    // ---------- narzędzia wątku ----------
    private <T> T get(Supplier<T> s) {
        if (stopping) throw new Stop();
        return CompletableFuture.supplyAsync(s, mc).join();
    }

    private void run(Runnable r) {
        get(() -> { r.run(); return null; });
    }

    private void waitTicks(int n) {
        long target = tick + n;
        synchronized (lock) {
            while (tick < target) {
                if (stopping) throw new Stop();
                try { lock.wait(100); } catch (InterruptedException e) { throw new Stop(); }
            }
        }
        if (stopping) throw new Stop();
    }

    private void key(KeyMapping k, boolean down) {
        if (down) held.add(k); else held.remove(k);
        run(() -> k.setDown(down));
    }

    private void releaseAll() {
        held.forEach(k -> k.setDown(false));
        held.clear();
    }

    private void say(String msg) {
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("§b[Wyrobisko] §f" + msg));
        });
    }

    private Stop fail(String msg) {
        say("§c" + msg);
        return new Stop();
    }

    // ---------- świat ----------
    private static BlockPos feet(LocalPlayer p) { return BlockPos.containing(p.getX(), p.getY() + 0.01, p.getZ()); }

    private boolean passable(BlockPos p) {
        BlockState st = mc.level.getBlockState(p);
        return st.getCollisionShape(mc.level, p).isEmpty() && st.getFluidState().isEmpty();
    }

    private boolean standable(BlockPos p) {
        return passable(p) && passable(p.above()) && !mc.level.getBlockState(p.below()).getCollisionShape(mc.level, p.below()).isEmpty();
    }

    private boolean mineable(BlockPos p) {
        BlockState st = mc.level.getBlockState(p);
        return !st.isAir() && st.getFluidState().isEmpty() && st.getDestroySpeed(mc.level, p) >= 0;
    }

    private boolean lavaNear(BlockPos p) {
        if (mc.level.getBlockState(p).getFluidState().is(FluidTags.LAVA)) return true;
        for (Direction d : Direction.values())
            if (mc.level.getBlockState(p.relative(d)).getFluidState().is(FluidTags.LAVA)) return true;
        return false;
    }

    /** Trasa po wolnych polach obszaru do pola sąsiadującego z celem; null, gdy się nie da. */
    private List<BlockPos> path(BlockPos from, BlockPos goal) {
        return get(() -> {
            Map<BlockPos, BlockPos> parent = new HashMap<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            parent.put(from, from);
            queue.add(from);
            while (!queue.isEmpty() && parent.size() < 6000) {
                BlockPos cur = queue.poll();
                if (Math.abs(cur.getX() - goal.getX()) + Math.abs(cur.getZ() - goal.getZ()) == 1 && cur.getY() == goal.getY()) {
                    LinkedList<BlockPos> way = new LinkedList<>();
                    for (BlockPos p = cur; !p.equals(from); p = parent.get(p)) way.addFirst(p);
                    return way;
                }
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos next = cur.relative(d);
                    if (parent.containsKey(next) || !standable(next)) continue;
                    parent.put(next, cur);
                    queue.add(next);
                }
            }
            return null;
        });
    }

    // ---------- ruch i kopanie ----------
    private void aim(float yaw, float pitch) {
        run(() -> {
            LocalPlayer p = mc.player;
            p.setYRot(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()) * 0.5f);
            p.setXRot(p.getXRot() + (pitch - p.getXRot()) * 0.5f);
        });
    }

    private void lookAt(BlockPos pos) {
        Vec3 d = get(() -> Vec3.atCenterOf(pos).subtract(mc.player.getEyePosition()));
        aim((float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z))));
    }

    private boolean walkTo(BlockPos step) {
        double x = step.getX() + 0.5, z = step.getZ() + 0.5;
        for (int i = 0; i < 40; i++) {
            Vec3 now = get(() -> mc.player.position());
            if (Math.hypot(x - now.x, z - now.z) <= 0.3) {
                key(mc.options.keyUp, false);
                return true;
            }
            float yaw = (float) Math.toDegrees(Math.atan2(-(x - now.x), z - now.z));
            aim(yaw, 10);
            key(mc.options.keyUp, Math.abs(Mth.wrapDegrees(yaw - get(() -> mc.player.getYRot()))) < 25);
            waitTicks(1);
        }
        key(mc.options.keyUp, false);
        return false;
    }

    private void mine(BlockPos pos) {
        if (!get(() -> mineable(pos))) return;
        if (get(() -> lavaNear(pos))) throw fail("Lawa przy " + pos.toShortString() + ", zatrzymuję");
        checkPickaxe();
        for (int i = 0; i < 3; i++) { lookAt(pos); waitTicks(1); }
        key(mc.options.keyAttack, true);
        for (int t = 0; t < 200 && get(() -> mineable(pos)); t++) {
            lookAt(pos);
            if (t % 10 == 9) checkPickaxe();
            key(mc.options.keyAttack, true);
            waitTicks(1);
        }
        key(mc.options.keyAttack, false);
    }

    private int pickaxePercent() {
        return get(() -> {
            ItemStack s = mc.player.getMainHandItem();
            return s.isDamageableItem() ? 100 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage() : 100;
        });
    }

    /** Przy niskiej wytrzymałości: stop, /fix all, dalej tylko gdy naprawa zadziałała. */
    private void checkPickaxe() {
        Config c = Wyrobisko.config;
        if (pickaxePercent() > c.fixPercent) return;
        run(this::releaseAll);
        if (!c.autoFix) throw fail("Kilof ma " + pickaxePercent() + "%, zatrzymuję");
        status = "Naprawiam kilof";
        String cmd = c.fixCommand.startsWith("/") ? c.fixCommand.substring(1) : c.fixCommand;
        run(() -> mc.player.connection.sendCommand(cmd));
        for (int i = 0; i < 20 && pickaxePercent() <= c.fixPercent; i++) waitTicks(5);
        if (pickaxePercent() <= c.fixPercent) throw fail("/" + cmd + " nie naprawiło kilofa, zatrzymuję");
        status = "Kopię";
    }

    private void script() {
        try {
            for (int column = 0; column < width; column++) {
                for (int step = 0; step < length; step++) {
                    int along = column % 2 == 0 ? step : length - 1 - step; // wężyk
                    cell(origin.relative(forward, along).relative(side, column));
                    done++;
                }
            }
            say("§aGotowe: obszar wykopany");
        } catch (Stop ignored) {
        } catch (Exception e) {
            e.printStackTrace();
            say("§cBłąd: " + e);
        } finally {
            mc.execute(() -> {
                releaseAll();
                thread = null;
            });
        }
    }

    private void cell(BlockPos target) {
        status = "Kopię";
        BlockPos here = get(() -> feet(mc.player));
        if (here.getY() < origin.getY()) throw fail("Spadłem poniżej obszaru, zatrzymuję");
        if (get(() -> passable(target.below()) && passable(target.below(2)))) {
            say("Dziura w " + target.toShortString() + ", omijam to pole");
            return;
        }
        if (!here.equals(target)) {
            List<BlockPos> way = path(here, target);
            if (way == null) {
                say("Nie ma dojścia do " + target.toShortString() + ", omijam");
                return;
            }
            for (BlockPos p : way) if (!walkTo(p)) return;
        }
        // od dołu do góry; drugi przebieg łapie żwir i piasek, który spadł
        for (int pass = 0; pass < 3; pass++)
            for (int h = 0; h < height; h++) mine(target.above(h));
        if (get(() -> standable(target))) walkTo(target);
    }
}
