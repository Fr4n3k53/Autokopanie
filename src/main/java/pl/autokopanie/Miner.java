package pl.autokopanie;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Logika skryptu w osobnym wątku. Wszystko, co dotyka gry, idzie przez get()/run() na wątek klienta. */
public class Miner {
    private static final class Stop extends RuntimeException {}

    private final Minecraft mc = Minecraft.getInstance();
    private final Object lock = new Object();
    private final Set<KeyMapping> held = ConcurrentHashMap.newKeySet();
    private final Map<BlockPos, Long> cooldowns = new HashMap<>();
    private volatile Thread thread;
    private String sessionSector = "";
    private Direction look = Direction.NORTH, dir1 = Direction.NORTH; // ustalane przy starcie
    private volatile Set<String> targets = Set.of(); // ustalane przy starcie
    private volatile boolean stopping;
    private volatile long tick; // nie rośnie podczas pauzy
    public volatile boolean paused;
    public volatile String status = "";
    public volatile int gained;
    private volatile long endTick;
    private long startTick, lastEc;
    private double minX, maxX, minZ, maxZ; // zajęty obszar w bieżącym etapie

    // ---------- dane dla nakładki ----------
    public volatile String notice = "";
    public volatile long noticeUntil, summaryUntil;
    public volatile float progress = -1;
    public volatile int unloads;
    private final int[] history = new int[30];
    private volatile long historySlot;

    public int[] history() {
        synchronized (history) {
            advanceHistory();
            int[] out = new int[history.length];
            for (int i = 0; i < out.length; i++)
                out[i] = history[(int) Math.floorMod(historySlot - out.length + 1 + i, (long) out.length)];
            return out;
        }
    }

    private void advanceHistory() {
        long slot = (tick - startTick) / 200;
        while (historySlot < slot) history[(int) (++historySlot % history.length)] = 0;
    }

    private void addHistory(int amount) {
        synchronized (history) {
            advanceHistory();
            history[(int) (historySlot % history.length)] += amount;
        }
    }

    private void notice(String text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 4000;
        if (AutoKopanie.config.sounds) mc.execute(() -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.0f)));
    }

    // ---------- mapa ----------
    public final Set<Long> visited = ConcurrentHashMap.newKeySet();
    public final Set<Long> hazards = ConcurrentHashMap.newKeySet();
    public final Set<Long> chestMarks = ConcurrentHashMap.newKeySet();
    private double baseY;
    private boolean firstLane; // od końca tunelu do końca pierwszego pasa etapu 1

    public static long column(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }

    // ---------- sterowanie ----------
    public boolean isRunning() { return thread != null; }

    public void toggle() { if (isRunning()) stop(); else start(); }

    public void togglePause() { if (isRunning()) paused = !paused; }

    public void stop() { stopping = true; }

    public void start() {
        if (isRunning() || mc.player == null) return;
        stopping = false;
        paused = false;
        gained = 0;
        startTick = tick;
        targets = Sector.current().dropSet();
        sessionSector = Sector.current().key();
        look = mc.player.getDirection();
        dir1 = direction(AutoKopanie.config.dir1);
        unloads = 0;
        progress = -1;
        visited.clear();
        hazards.clear();
        chestMarks.clear();
        summaryUntil = 0;
        synchronized (history) { Arrays.fill(history, 0); historySlot = 0; }
        lastEc = -100_000;
        Thread t = new Thread(this::script, "autokopanie");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    public String time() {
        long s = ((thread != null ? tick : endTick) - startTick) / 20; // bez czasu pauzy
        return String.format("%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    private static final Direction[] COMPASS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private Direction direction(int option) { return option >= 0 && option < 4 ? COMPASS[option] : look; }

    public int perHour() {
        long t = (thread != null ? tick : endTick) - startTick;
        return t < 200 ? 0 : (int) (gained * 72_000L / t);
    }

    private boolean blocked() { return paused || mc.gui.screen() instanceof MinerScreen; }

    public void applyKeys() {
        if (isRunning()) held.forEach(k -> k.setDown(!blocked() && !stopping));
    }

    public void onTick() {
        if (mc.player == null) stopping = true;
        if (isRunning() && mc.player != null)
            visited.add(column(mc.player.getBlockX(), mc.player.getBlockZ()));
        synchronized (lock) {
            if (!blocked()) tick++;
            lock.notifyAll();
        }
    }

    // ---------- narzędzia ----------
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

    private void releaseKeys() {
        held.forEach(k -> k.setDown(false));
        held.clear();
    }

    private void say(String msg) {
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("§6[Sztolnia] §f" + msg));
        });
    }

    private void command(String cmd, int wait) {
        run(() -> mc.player.connection.sendCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd));
        waitTicks(wait);
    }

    private LocalPlayer player() { return mc.player; }

    private BlockPos feet() {
        return get(() -> BlockPos.containing(player().getX(), player().getY() + 0.01, player().getZ()));
    }

    private BlockState state(BlockPos p) { return get(() -> mc.level.getBlockState(p)); }

    private boolean solid(BlockPos p) {
        BlockState s = state(p);
        return !s.isAir() && !(s.getBlock() instanceof LiquidBlock);
    }

    private boolean lava(BlockPos p) {
        if (!state(p).getFluidState().is(FluidTags.LAVA)) return false;
        say("§cSTOP: lawa na " + p.toShortString());
        notice("§cSTOP: lawa!");
        return true;
    }

    // ---------- kamera ----------
    private void turn(float yaw, float pitch, float speed) {
        run(() -> {
            LocalPlayer p = player();
            p.setYRot(p.getYRot() + net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot()) * speed);
            p.setXRot(p.getXRot() + (pitch - p.getXRot()) * speed);
        });
    }

    private float yawTo(double x, double z) {
        return get(() -> (float) Math.toDegrees(Math.atan2(-(x - player().getX()), z - player().getZ())));
    }

    private void lookAt(BlockPos pos, float speed) {
        Vec3 d = get(() -> Vec3.atCenterOf(pos).subtract(player().getEyePosition()));
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z)));
        turn(yaw, pitch, speed);
    }

    // ---------- główny przebieg ----------
    private void script() {
        try {
            for (int round = 0; ; round++) {
                Config c = AutoKopanie.config;
                firstLane = false;
                if (c.tunnel && (round == 0 || c.after2 == 3)) {
                    tunnel();
                    firstLane = true;
                }
                if (c.phase1) macro1();
                firstLane = false;
                if (c.phase2) macro2();
                if (c.after2 < 2) break;
                checkStops();
                waitTicks(10);
            }
        } catch (Stop ignored) {
        } catch (Exception e) {
            e.printStackTrace();
            say("§cBłąd: " + e);
        } finally {
            mc.execute(() -> {
                releaseKeys();
                endTick = tick;
                thread = null;
                Stats.add(sessionSector, gained, (endTick - startTick) / 20);
                summaryUntil = System.currentTimeMillis() + 10_000;
                if (System.currentTimeMillis() >= noticeUntil) notice("Sztolnia zatrzymana");
                say("Wyłączone");
            });
        }
    }

    // ---------- etap 1: zejście i tunel 2x2 ----------
    private boolean mine(BlockPos pos) {
        if (!solid(pos)) return true;
        if (lava(pos)) throw new Stop();
        checkStops();
        for (int i = 0; i < 2; i++) { lookAt(pos, 0.34f); waitTicks(1); }
        key(mc.options.keyAttack, true);
        for (int t = 0; t < 120 && solid(pos); t++) {
            if (lava(pos)) throw new Stop();
            lookAt(pos, 0.34f);
            waitTicks(1);
        }
        key(mc.options.keyAttack, false);
        return !solid(pos);
    }

    private void tunnel() {
        Config c = AutoKopanie.config;
        Direction dir = direction(c.tunnelDir);
        Direction side = c.tunnelRight ? dir.getClockWise() : dir.getCounterClockWise();
        float yaw = dir.toYRot();

        status = "Zejście";
        BlockPos start = feet();
        int goal = start.getY() - c.dropDepth;
        key(mc.options.keyShift, c.sneak);
        for (int guard = 0; guard < c.dropDepth * 4 && feet().getY() > goal; guard++) {
            BlockPos below = new BlockPos(start.getX(), feet().getY() - 1, start.getZ());
            if (lavaAround(below)) throw new Stop();
            if (holeUnder(below)) { notice("§eDziura pod spodem, dalej nie schodzę"); break; }
            mine(below);
            waitTicks(2);
        }
        key(mc.options.keyShift, false);

        status = "Tunel";
        progress = 0;
        BlockPos anchor = feet();
        for (int i = 0; i < c.corridor; i++) {
            BlockPos axis = anchor.relative(dir, i);
            if (holeUnder(axis) || lava(axis.below())) { notice("§eDziura w korytarzu, kończę tunel"); break; }
            // wężykiem od skrajnej kolumny do osi: dół-góra, góra-dół, ...
            List<BlockPos> slice = new ArrayList<>();
            for (int w = c.tunnelWidth - 1, n = 0; w >= 0; w--, n++)
                for (int h = 0; h < c.tunnelHeight; h++)
                    slice.add(axis.relative(side, w).above(n % 2 == 0 ? h : c.tunnelHeight - 1 - h));
            for (int attempt = 0; attempt < 3; attempt++) {
                boolean clear = true;
                for (BlockPos b : slice) {
                    if (solid(b) && lavaAround(b)) throw new Stop();
                    clear &= mine(b);
                }
                if (clear) break;
            }
            progress = (i + 1f) / c.corridor;
            if (i + 1 < c.corridor) stepTo(axis, yaw);
        }
        key(mc.options.keyUp, true);
        for (int i = 0; i < 5; i++) { turn(yaw, 0, 0.5f); waitTicks(1); }
        key(mc.options.keyUp, false);
    }

    private void stepTo(BlockPos p, float yawAfter) {
        double x = p.getX() + 0.5, z = p.getZ() + 0.5;
        key(mc.options.keyUp, true);
        for (int i = 0; i < 12; i++) {
            if (get(() -> Math.hypot(x - player().getX(), z - player().getZ())) <= 0.35) break;
            turn(yawTo(x, z), 0, 0.45f);
            waitTicks(1);
        }
        key(mc.options.keyUp, false);
        for (int i = 0; i < 3; i++) { turn(yawAfter, 0, 0.5f); waitTicks(1); }
    }

    // ---------- etap 2: pasy w bok, aż przestaną wpadać przedmioty ----------
    private long lastGain;
    private int lastCount;
    private boolean depleted;

    private void warmup() {
        key(mc.options.keyAttack, true);
        waitTicks(AutoKopanie.config.warmupTicks);
    }

    private void trackGain() {
        int now = count();
        if (now > lastCount) { gained += now - lastCount; addHistory(now - lastCount); lastGain = tick; }
        lastCount = now;
    }

    // ---------- bezpieczeństwo ----------
    /** true, gdy tuż przed postacią w stronę d jest lawa, dziura albo niezniszczalna ściana. */
    private boolean danger(Direction d) {
        if (!AutoKopanie.config.safety) return false;
        return get(() -> {
            Vec3 p = player().position();
            BlockPos next = BlockPos.containing(p.x + d.getStepX() * 0.8, p.y + 0.01, p.z + d.getStepZ() * 0.8);
            String what = null;
            for (BlockPos b : new BlockPos[]{next, next.above(), next.below()}) {
                if (mc.level.getBlockState(b).getFluidState().is(FluidTags.LAVA)) what = "lawa";
            }
            if (what == null && passable(next) && passable(next.below()) && passable(next.below(2))) what = "dziura";
            boolean wall = false;
            for (BlockPos b : new BlockPos[]{next, next.above()}) {
                BlockState st = mc.level.getBlockState(b);
                if (!st.isAir() && st.getFluidState().isEmpty() && st.getDestroySpeed(mc.level, b) < 0) wall = true;
            }
            if (what == null) return wall;
            if (hazards.add(column(next.getX(), next.getZ()))) notice("§eOmijam: " + what);
            return true;
        });
    }

    /** Czy w stronę d, najdalej 3,5 bloku przed postacią, jest coś niezniszczalnego (bedrock). */
    private boolean bedrockAhead(Direction d) {
        return get(() -> {
            Vec3 p = player().position();
            BlockPos at = BlockPos.containing(p.x, p.y + 0.01, p.z);
            for (int i = 1; i <= 4; i++) {
                BlockPos front = at.relative(d, i);
                // odległość od postaci do bliższej ściany bloku
                double dist = Math.abs(d.getStepX() != 0 ? front.getX() + 0.5 - p.x : front.getZ() + 0.5 - p.z) - 0.5;
                if (dist > 3.5) break;
                for (BlockPos b : new BlockPos[]{front, front.above()}) {
                    BlockState st = mc.level.getBlockState(b);
                    if (!st.isAir() && st.getFluidState().isEmpty() && st.getDestroySpeed(mc.level, b) < 0) return true;
                }
            }
            return false;
        });
    }

    /** Drabinka tuż za plecami (do ok. 0,6 bloku), od poziomu pod nogami po 2 nad, także gdy postać stoi między kratkami. */
    private boolean ladderBehind(Direction facing) {
        return get(() -> {
            Vec3 p = player().position();
            Direction back = facing.getOpposite(), side = facing.getClockWise();
            for (double offset : new double[]{-0.3, 0, 0.3}) {
                BlockPos at = BlockPos.containing(p.x + side.getStepX() * offset, p.y + 0.01, p.z + side.getStepZ() * offset);
                for (int i = 0; i <= 1; i++) {
                    BlockPos b = at.relative(back, i);
                    // blok obok liczy się dopiero, gdy postać jest już przy jego ścianie
                    double dist = Math.abs(back.getStepX() != 0 ? b.getX() + 0.5 - p.x : b.getZ() + 0.5 - p.z) - 0.5;
                    if (i == 1 && dist > 0.6) continue;
                    for (int h = -1; h <= 2; h++)
                        if (mc.level.getBlockState(b.above(h)).is(BlockTags.CLIMBABLE)) return true;
                }
            }
            return false;
        });
    }

    private boolean lavaAround(BlockPos p) {
        if (!AutoKopanie.config.safety) return false;
        for (Direction d : Direction.values()) if (lava(p.relative(d))) return true;
        return false;
    }

    private boolean holeUnder(BlockPos floorCell) {
        return AutoKopanie.config.safety && get(() -> passable(floorCell.below()) && passable(floorCell.below(2)));
    }

    /** Kropki pokazujące, którędy bot zaraz pójdzie (tylko u Ciebie, to cząsteczki). */
    private void trail(Direction d) {
        if (!AutoKopanie.config.trail || tick % 5 != 0) return;
        run(() -> {
            Vec3 p = player().position();
            for (int i = 1; i <= 8; i++)
                mc.level.addParticle(ParticleTypes.END_ROD, p.x + d.getStepX() * i, p.y + 0.15, p.z + d.getStepZ() * i, 0, 0, 0);
        });
    }

    // ---------- limit obszaru ----------
    private void resetBox() {
        Vec3 p = get(() -> player().position());
        minX = maxX = p.x;
        minZ = maxZ = p.z;
        baseY = p.y;
    }

    /** true, gdy kolejny krok w stronę d rozszerzyłby obszar ponad limit bloków. */
    private boolean atLimit(Direction d) {
        Vec3 p = get(() -> player().position());
        minX = Math.min(minX, p.x);
        maxX = Math.max(maxX, p.x);
        minZ = Math.min(minZ, p.z);
        maxZ = Math.max(maxZ, p.z);
        Config c = AutoKopanie.config;
        // wzdłuż kierunku etapu 1 liczy się długość, w poprzek szerokość
        double span = (d.getAxis() == dir1.getAxis() ? c.depth : c.maxLane) - 1.3;
        return switch (d) {
            case EAST -> p.x - minX >= span;
            case WEST -> maxX - p.x >= span;
            case SOUTH -> p.z - minZ >= span;
            default -> maxZ - p.z >= span;
        };
    }

    /** Jeden pas: kończy się na limicie bloków, przy zablokowaniu albo po 30 s. */
    private boolean ladderHit; // ostatni pas przerwała drabinka

    private void lane(KeyMapping k, Direction move, float yaw, float pitch, boolean stopWhenDepleted) {
        // etap 2 nie czeka na brak dropu: to tam pilnujemy drabinek za plecami
        boolean watchLadder = !stopWhenDepleted && AutoKopanie.config.ladderTurn;
        Direction facing = k == mc.options.keyDown ? move.getOpposite() : move;
        ladderHit = false;
        // drabinka, która była za plecami już na starcie pasa, nie liczy się, póki nie zniknie z zasięgu
        boolean oldLadder = watchLadder && k == mc.options.keyUp && ladderBehind(facing);
        Vec3 last = get(() -> player().position());
        for (int i = 0, stuck = 0; i < 600 && stuck < 20; i++) {
            if (atLimit(move) || danger(move)) break;
            if (watchLadder) {
                if (!ladderBehind(facing)) oldLadder = false;
                else if (!oldLadder) {
                    ladderHit = true;
                    notice("Drabinka: w bok i prosto");
                    break;
                }
            }
            if (AutoKopanie.config.safety && get(() -> player().getY()) < baseY - 1.5) {
                say("Spadłem niżej, zatrzymuję");
                notice("§cSpadek! Zatrzymuję");
                throw new Stop();
            }
            trail(move);
            checkStops();
            if (i % 10 == 0) storeIfFull();
            key(mc.options.keyAttack, true);
            key(k, true);
            turn(yaw, pitch, 1);
            trackGain();
            if (stopWhenDepleted && tick - lastGain >= AutoKopanie.config.noGainMs / 50) {
                // brak dropu to za mało: do rogu dopiero, gdy przed nosem jest bedrock
                if (!AutoKopanie.config.bedrockCheck || bedrockAhead(dir1)) { depleted = true; break; }
                lastGain = tick;
            }
            waitTicks(1);
            Vec3 now = get(() -> player().position());
            stuck = Math.abs(now.x - last.x) + Math.abs(now.z - last.z) < 0.02 ? stuck + 1 : 0;
            last = now;
        }
        key(k, false);
    }

    private static double along(Vec3 p, Direction d) { return p.x * d.getStepX() + p.z * d.getStepZ(); }

    private void stepForward() {
        Config c = AutoKopanie.config;
        if (c.stepBlocks == 0) { // po czasie
            key(mc.options.keyUp, true);
            waitTicks(c.stepTicks);
            key(mc.options.keyUp, false);
        } else { // o zadaną liczbę bloków
            double goal = along(get(() -> player().position()), dir1) + c.stepBlocks - 0.25;
            key(mc.options.keyUp, true);
            for (int i = 0; i < 40 * c.stepBlocks && along(get(() -> player().position()), dir1) < goal; i++) waitTicks(1);
            key(mc.options.keyUp, false);
        }
        waitTicks(c.settleTicks);
    }

    private void macro1() {
        Config c = AutoKopanie.config;
        float yaw = dir1.toYRot();
        status = "Kopanie (etap 1)";
        progress = -1;
        depleted = false;
        turn(yaw, c.pitch1, 1);
        waitTicks(20);
        warmup();
        lastCount = count();
        lastGain = tick;
        resetBox();
        boolean right = c.startRight;
        for (int lanes = 1; ; lanes++) {
            lane(right ? mc.options.keyRight : mc.options.keyLeft,
                    right ? dir1.getClockWise() : dir1.getCounterClockWise(), yaw, c.pitch1, true);
            firstLane = false;
            if (depleted || (c.lanes1 > 0 && lanes >= c.lanes1) || atLimit(dir1) || danger(dir1)) break;
            stepForward();
            lastGain = tick;
            right = !right;
        }
        releaseKeys0();
    }

    private void releaseKeys0() { run(this::releaseKeys); }

    private void walkUntilWall(Direction d) {
        float yaw = d.toYRot();
        turn(yaw, 0, 1);
        waitTicks(2);
        resetBox();
        key(mc.options.keyUp, true);
        Vec3 last = get(() -> player().position());
        for (int i = 0, stuck = 0; i < 400 && stuck < 8 && !atLimit(d) && !danger(d); i++) {
            trail(d);
            turn(yaw, 0, 1);
            waitTicks(1);
            Vec3 now = get(() -> player().position());
            stuck = Math.abs(now.x - last.x) + Math.abs(now.z - last.z) < 0.02 ? stuck + 1 : 0;
            last = now;
        }
        key(mc.options.keyUp, false);
        waitTicks(3);
    }

    // ---------- etap 2 ----------
    private void macro2() {
        Config c = AutoKopanie.config;
        Direction forward = c.dir2 == 0 ? dir1.getClockWise() : direction(c.dir2 - 1);
        Direction side = c.sideLeft2 ? forward.getCounterClockWise() : forward.getClockWise();
        if (c.corner) { // róg, z którego pasy idą w głąb obszaru
            status = "Idę do rogu";
            walkUntilWall(side.getOpposite());
            walkUntilWall(forward.getOpposite());
        }
        status = "Kopanie (etap 2)";
        progress = -1;
        float yaw = forward.toYRot();
        turn(yaw, c.pitch2, 1);
        warmup();
        lastCount = count();
        resetBox();
        boolean ahead = true;
        for (int lanes = 1; ; lanes++) {
            lane(ahead ? mc.options.keyUp : mc.options.keyDown, ahead ? forward : forward.getOpposite(), yaw, c.pitch2, false);
            if (c.lanes2 > 0 && lanes >= c.lanes2) break;
            if (atLimit(side)) {
                if (c.after2 != 0) break;
                side = side.getOpposite(); // koniec obszaru: wracamy pasami
            }
            if (danger(side)) {
                if (c.after2 >= 2) break;
                side = side.getOpposite();
                if (danger(side)) { notice("§cBrak bezpiecznego przejścia"); break; }
            }
            boolean toRight = side == forward.getClockWise();
            double before = along(get(() -> player().position()), side);
            stepSide(side, toRight ? mc.options.keyRight : mc.options.keyLeft, toRight ? mc.options.keyLeft : mc.options.keyRight);
            // ściana, której nie wykryły inne warunki: postać się nie przesunęła
            if (c.after2 >= 2 && along(get(() -> player().position()), side) - before < 0.4) break;
            ahead = ladderHit || !ahead; // po drabince zawsze do przodu
        }
        if (c.after2 >= 2) returnToStart(forward, side);
    }

    /** Powrót do rogu startowego (domyślnie południowo-zachodni) i obrót w kierunku etapu 2 (wschód). */
    private void returnToStart(Direction forward, Direction side) {
        status = "Wracam na start";
        releaseKeys0();
        walkUntilWall(forward.getOpposite());
        walkUntilWall(side);
        turn(forward.toYRot(), 0, 1);
        waitTicks(10);
        look = forward; // tunel "gdzie patrzę" ruszy w tę stronę
    }

    private void stepSide(Direction d, KeyMapping go, KeyMapping back) {
        int width = AutoKopanie.config.laneWidth;
        BlockPos f = feet();
        double target = along(new Vec3(f.getX() + 0.5, 0, f.getZ() + 0.5), d) + width;
        key(go, true);
        for (int i = 0; i < 6 * width && target - along(get(() -> player().position()), d) > 0.5; i++) waitTicks(1);
        key(go, false);
        for (int i = 0; i < 4; i++) {
            double off = target - along(get(() -> player().position()), d);
            if (Math.abs(off) <= 0.16) break;
            KeyMapping nudge = off > 0 ? go : back;
            key(nudge, true);
            waitTicks(1);
            key(nudge, false);
            waitTicks(1);
        }
    }

    // ---------- warunki zatrzymania ----------
    private void checkStops() {
        Config c = AutoKopanie.config;
        String reason = null;
        if (c.stopMinutes > 0 && tick - startTick >= c.stopMinutes * 1200L) reason = "Minął ustawiony czas";
        else if (c.stopItems > 0 && gained >= c.stopItems) reason = "Zebrano ustawioną ilość";
        else if (c.stopDurability > 0 && get(() -> {
            ItemStack s = player().getMainHandItem();
            return s.isDamageableItem() && (s.getMaxDamage() - s.getDamageValue()) * 100 < s.getMaxDamage() * c.stopDurability;
        })) reason = "Kilof prawie zniszczony";
        if (reason == null) return;
        say(reason);
        notice("§e" + reason);
        throw new Stop();
    }

    // ---------- ekwipunek, ender chest, skrzynie ----------
    private boolean isTarget(ItemStack s) {
        return !s.isEmpty() && targets.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
    }

    private int count() {
        return get(() -> player().getInventory().getNonEquipmentItems().stream()
                .filter(this::isTarget).mapToInt(ItemStack::getCount).sum());
    }

    private boolean inventoryFull() {
        // niepełny stack szukanego przedmiotu to nadal wolne miejsce
        return get(() -> player().getInventory().getNonEquipmentItems().stream()
                .noneMatch(s -> s.isEmpty() || (isTarget(s) && s.getCount() < s.getMaxStackSize()))) && count() > 0;
    }

    private AbstractContainerMenu waitContainer(int max) {
        for (int i = 0; i < max; i++) {
            AbstractContainerMenu m = get(() -> player().containerMenu == player().inventoryMenu ? null : player().containerMenu);
            if (m != null) { waitTicks(4); return m; }
            waitTicks(1);
        }
        return null;
    }

    private void close() {
        waitTicks(4);
        run(() -> player().closeContainer());
        waitTicks(8);
    }

    /** Shift+klik na slotach z przedmiotem w zakresie [from, to). */
    private void quickMove(AbstractContainerMenu m, int from, int to) {
        for (int i = from; i < to; i++) {
            int slot = i;
            if (!get(() -> isTarget(m.getSlot(slot).getItem()))) continue;
            run(() -> mc.gameMode.handleContainerInput(m.containerId, slot, 0, ContainerInput.QUICK_MOVE, player()));
            waitTicks(2);
        }
    }

    private void storeIfFull() {
        Config c = AutoKopanie.config;
        if (!c.enderChest || tick - lastEc < 120 || !inventoryFull()) return;
        lastEc = tick;
        releaseKeys0();
        waitTicks(6);
        command(c.cmdEc, 0);
        AbstractContainerMenu m = waitContainer(60);
        if (m == null) { say("Nie udało się otworzyć ender chesta, spróbuję za minutę"); lastEc = tick + 1080; warmup(); return; }
        int playerStart = get(() -> m.slots.size()) - 36;
        int before = count();
        quickMove(m, playerStart, playerStart + 36);
        boolean nothingMoved = count() >= before;
        close();
        if (nothingMoved || inventoryFull()) goUnload();
        warmup();
        lastCount = count();
        lastGain = tick;
    }

    private void goUnload() {
        Config c = AutoKopanie.config;
        if (!c.unload) { say("Ekwipunek i ender chest pełne"); notice("§cEkwipunek i ender chest pełne"); throw new Stop(); }
        String previous = status;
        status = "Rozładunek";
        unloads++;
        notice("Ekwipunek pełny, rozładunek");
        Vec3 home = get(() -> player().position());
        float yaw = get(() -> player().getYRot()), pitch = get(() -> player().getXRot());
        waitTicks(20);
        command(c.cmdSetHome, 40);
        command(c.cmdPlot, 20);
        unloadToChests();
        waitTicks(25);
        command(c.cmdHome, 100);
        if (c.safety && get(() -> player().position().distanceTo(home)) > 4) {
            command(c.cmdHome, 160);
            if (get(() -> player().position().distanceTo(home)) > 4) {
                say("Powrót nie zadziałał. Dom zostaje zapisany, zatrzymuję.");
                notice("§cNie wróciłem do kopalni!");
                throw new Stop();
            }
        }
        if (!firstLane) { // 1 tick do przodu po teleporcie, poza pierwszym pasem po tunelu
            key(mc.options.keyUp, true);
            waitTicks(1);
            key(mc.options.keyUp, false);
        }
        command(c.cmdDelHome, 25);
        turn(yaw, pitch, 1);
        status = previous;
    }

    private List<BlockPos> findChests() {
        return get(() -> {
            BlockPos o = player().blockPosition();
            int r = AutoKopanie.config.unloadRadius;
            List<BlockPos> found = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(o.offset(-r, 0, -r), o.offset(r, 3, r))) {
                String id = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(p).getBlock()).toString();
                if (id.equals(AutoKopanie.config.chestBlock)) found.add(p.immutable());
            }
            found.sort(Comparator.comparingDouble(p -> p.distSqr(o)));
            for (BlockPos p : found) chestMarks.add(column(p.getX(), p.getZ()));
            return found;
        });
    }

    private void unloadToChests() {
        waitTicks(15);
        List<BlockPos> chests = findChests();
        if (chests.isEmpty()) { say("Brak skrzyń " + AutoKopanie.config.chestBlock); return; }
        boolean triedEc = false;
        for (int opens = 0; opens < 120; opens++) {
            if (count() == 0) {
                if (triedEc || !pullFromEnderChest()) return;
                triedEc = true;
            }
            BlockPos chest = nearestFree(chests); // zawsze najbliższa od miejsca, w którym stoi
            if (chest == null) { say("Brak wolnych skrzyń"); notice("§cBrak wolnych skrzyń"); return; }
            if (!inReach(chest) && !goToChest(chest)) {
                say("Nie mogę dojść do skrzyni " + chest.toShortString() + ", pomijam");
                skipChest(chest, 60_000);
                continue;
            }
            for (int i = 0; i < 7; i++) { lookAt(chest, 0.35f); waitTicks(1); }
            AbstractContainerMenu m = null;
            for (int attempt = 0; attempt < 2 && m == null; attempt++) {
                run(() -> mc.gameMode.useItemOn(player(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false)));
                m = waitContainer(30);
            }
            if (m == null) { skipChest(chest, 60_000); continue; }
            AbstractContainerMenu menu = m;
            int playerStart = get(() -> menu.slots.size()) - 36;
            int before = count();
            quickMove(menu, playerStart, playerStart + 36);
            int left = count();
            if (left < before) triedEc = false;
            boolean full = isFull(menu, playerStart);
            if (full && AutoKopanie.config.skipFull) markFull(chest);
            close();
            // tylko skrzynia, w której skończyło się miejsce, wypada z kolejki; wolna zostaje
            if (AutoKopanie.config.alwaysCooldown || full || left > 0) skipChest(chest, chestCooldown());
        }
    }

    private BlockPos nearestFree(List<BlockPos> chests) {
        Vec3 here = get(() -> player().position());
        long now = System.currentTimeMillis();
        return chests.stream()
                .filter(p -> cooldowns.getOrDefault(p, 0L) <= now)
                .filter(p -> !(AutoKopanie.config.skipFull && FullChests.contains(p)))
                .min(Comparator.comparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(here)))
                .orElse(null);
    }

    private boolean inReach(BlockPos chest) {
        return get(() -> player().getEyePosition().distanceTo(Vec3.atCenterOf(chest)) <= 3.6);
    }

    /** Pomija skrzynię (i drugą połówkę podwójnej) przez podany czas. */
    private void skipChest(BlockPos chest, long millis) {
        long until = System.currentTimeMillis() + millis;
        cooldowns.put(chest, until);
        BlockState st = state(chest);
        if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            cooldowns.put(chest.relative(ChestBlock.getConnectedDirection(st)), until);
    }

    /** Do końca: żadnego pustego slotu i żadnego niepełnego stacka szukanego przedmiotu. */
    private boolean isFull(AbstractContainerMenu m, int chestSlots) {
        return get(() -> {
            for (int i = 0; i < chestSlots; i++) {
                ItemStack s = m.getSlot(i).getItem();
                if (s.isEmpty() || (isTarget(s) && s.getCount() < s.getMaxStackSize())) return false;
            }
            return true;
        });
    }

    private void markFull(BlockPos chest) {
        FullChests.add(chest);
        BlockState st = state(chest);
        // druga połówka podwójnej skrzyni
        if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            FullChests.add(chest.relative(ChestBlock.getConnectedDirection(st)));
        notice("Skrzynia pełna, więcej jej nie otworzę");
    }

    private long chestCooldown() { return AutoKopanie.config.chestCooldownMin * 60_000L; }

    private boolean pullFromEnderChest() {
        command(AutoKopanie.config.cmdEc, 0);
        AbstractContainerMenu m = waitContainer(60);
        if (m == null) return false;
        int playerStart = get(() -> m.slots.size()) - 36;
        quickMove(m, 0, playerStart);
        close();
        return count() > 0;
    }

    // ---------- dojście do skrzyni z omijaniem przeszkód ----------
    private boolean passable(BlockPos p) {
        BlockState st = mc.level.getBlockState(p);
        return st.getCollisionShape(mc.level, p).isEmpty() && st.getFluidState().isEmpty();
    }

    private boolean standable(BlockPos p) {
        return passable(p) && passable(p.above())
                && !mc.level.getBlockState(p.below()).getCollisionShape(mc.level, p.below()).isEmpty();
    }

    /** BFS po kratkach: trasa do najbliższego wolnego miejsca obok skrzyni (pusta lista = już jesteśmy). */
    private List<BlockPos> findPath(BlockPos from, BlockPos chest) {
        return get(() -> {
            Map<BlockPos, BlockPos> parent = new HashMap<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            parent.put(from, from);
            queue.add(from);
            while (!queue.isEmpty() && parent.size() < 4000) {
                BlockPos cur = queue.poll();
                int dx = cur.getX() - chest.getX(), dz = cur.getZ() - chest.getZ(), dy = chest.getY() - cur.getY();
                if (dx * dx + dz * dz <= 4 && dy >= -1 && dy <= 3) {
                    LinkedList<BlockPos> path = new LinkedList<>();
                    for (BlockPos p = cur; !p.equals(from); p = parent.get(p)) path.addFirst(p);
                    return path;
                }
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    for (int h : new int[]{0, 1, -1}) {
                        BlockPos next = cur.relative(d).above(h);
                        if (parent.containsKey(next) || !standable(next)) continue;
                        if (h == 1 && !passable(cur.above(2))) continue;
                        if (h == -1 && !passable(cur.relative(d).above())) continue;
                        parent.put(next, cur);
                        queue.add(next);
                        break;
                    }
                }
            }
            return null;
        });
    }

    private boolean goToChest(BlockPos chest) {
        for (int plan = 0; plan < 3; plan++) {
            List<BlockPos> path = findPath(feet(), chest);
            if (path == null) return false;
            boolean ok = true;
            if (AutoKopanie.config.trail) run(() -> {
                for (BlockPos s : path)
                    mc.level.addParticle(ParticleTypes.END_ROD, s.getX() + 0.5, s.getY() + 0.2, s.getZ() + 0.5, 0, 0, 0);
            });
            for (int n = 0; n < path.size(); n++) {
                if (inReach(chest)) break; // wystarczy sięgnąć, nie trzeba dochodzić do końca
                // punkty pośrednie z dużą tolerancją, żeby nie zawracał po minięciu
                if (!walkStep(path.get(n), n == path.size() - 1 ? 0.35 : 0.65)) { ok = false; break; }
            }
            key(mc.options.keyUp, false);
            key(mc.options.keyJump, false);
            waitTicks(2);
            if (ok) return true;
            // zablokowany: cofnij się i wyznacz trasę od nowa
            key(mc.options.keyDown, true);
            waitTicks(4);
            key(mc.options.keyDown, false);
        }
        return false;
    }

    private boolean walkStep(BlockPos step, double tolerance) {
        double x = step.getX() + 0.5, z = step.getZ() + 0.5;
        for (int i = 0; i < 30; i++) {
            Vec3 now = get(() -> player().position());
            double dist = Math.hypot(x - now.x, z - now.z);
            if (dist <= tolerance && Math.abs(now.y - step.getY()) < 0.8) return true;
            float yaw = yawTo(x, z);
            float error = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - get(() -> player().getYRot())));
            turn(yaw, 0, 0.5f);
            // idź dopiero, gdy patrzysz mniej więcej w cel, żeby nie zahaczać o rogi skrzyń
            key(mc.options.keyUp, error < 30);
            key(mc.options.keyJump, step.getY() > now.y + 0.5);
            waitTicks(1);
        }
        return false;
    }
}
