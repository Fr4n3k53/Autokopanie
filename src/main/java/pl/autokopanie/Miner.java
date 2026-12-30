package pl.autokopanie;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LiquidBlock;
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
        unloads = 0;
        progress = -1;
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
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("§6[AutoKopanie] §f" + msg));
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
            if (AutoKopanie.config.tunnel) tunnel();
            if (AutoKopanie.config.phase1) macro1();
            if (AutoKopanie.config.phase2) macro2();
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
                if (System.currentTimeMillis() >= noticeUntil) notice("AutoKopanie zatrzymane");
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
        Direction dir = get(() -> player().getDirection());
        Direction side = dir.getCounterClockWise(); // w lewo od osi
        float yaw = dir.toYRot();

        status = "Zejście";
        BlockPos start = feet();
        int goal = start.getY() - c.dropDepth;
        key(mc.options.keyShift, c.sneak);
        for (int guard = 0; guard < c.dropDepth * 4 && feet().getY() > goal; guard++) {
            BlockPos below = new BlockPos(start.getX(), feet().getY() - 1, start.getZ());
            if (lava(below)) throw new Stop();
            mine(below);
            waitTicks(2);
        }
        key(mc.options.keyShift, false);

        status = "Tunel";
        progress = 0;
        BlockPos anchor = feet();
        for (int i = 0; i < c.corridor; i++) {
            BlockPos axis = anchor.relative(dir, i);
            BlockPos left = axis.relative(side);
            BlockPos[] slice = { left, left.above(), axis.above(), axis };
            for (int attempt = 0; attempt < 3; attempt++) {
                boolean clear = true;
                for (BlockPos b : slice) clear &= mine(b);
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

    // ---------- limit obszaru ----------
    private void resetBox() {
        Vec3 p = get(() -> player().position());
        minX = maxX = p.x;
        minZ = maxZ = p.z;
    }

    /** true, gdy kolejny krok w kierunku (dx, dz) rozszerzyłby obszar ponad limit bloków. */
    private boolean atLimit(int dx, int dz) {
        Vec3 p = get(() -> player().position());
        minX = Math.min(minX, p.x);
        maxX = Math.max(maxX, p.x);
        minZ = Math.min(minZ, p.z);
        maxZ = Math.max(maxZ, p.z);
        double span = AutoKopanie.config.maxLane - 1.3; // zapas na pęd postaci
        if (dx > 0) return p.x - minX >= span;
        if (dx < 0) return maxX - p.x >= span;
        if (dz > 0) return p.z - minZ >= span;
        return maxZ - p.z >= span;
    }

    /** Jeden pas: kończy się na limicie bloków, przy zablokowaniu albo po 30 s. */
    private void lane(KeyMapping k, int dx, float yaw, float pitch, boolean stopWhenDepleted) {
        Vec3 last = get(() -> player().position());
        for (int i = 0, stuck = 0; i < 600 && stuck < 20; i++) {
            if (atLimit(dx, 0)) break;
            checkStops();
            if (i % 10 == 0) storeIfFull();
            key(mc.options.keyAttack, true);
            key(k, true);
            turn(yaw, pitch, 1);
            trackGain();
            if (stopWhenDepleted && tick - lastGain >= AutoKopanie.config.noGainMs / 50) { depleted = true; break; }
            waitTicks(1);
            Vec3 now = get(() -> player().position());
            stuck = Math.abs(now.x - last.x) < 0.02 ? stuck + 1 : 0;
            last = now;
        }
        key(k, false);
    }

    private void macro1() {
        status = "Kopanie (etap 1)";
        progress = -1;
        depleted = false;
        turn(180, 15, 1);
        waitTicks(20);
        warmup();
        lastCount = count();
        lastGain = tick;
        resetBox();
        // yaw 180: "lewo" to zachód (-X), "prawo" to wschód (+X), "przód" to -Z
        KeyMapping side = AutoKopanie.config.startRight ? mc.options.keyRight : mc.options.keyLeft;
        while (true) {
            lane(side, side == mc.options.keyLeft ? -1 : 1, 180, 15, true);
            if (depleted || atLimit(0, -1)) break;
            key(mc.options.keyUp, true);
            waitTicks(AutoKopanie.config.stepTicks);
            key(mc.options.keyUp, false);
            waitTicks(AutoKopanie.config.settleTicks);
            lastGain = tick;
            side = side == mc.options.keyLeft ? mc.options.keyRight : mc.options.keyLeft;
        }
        status = "Idę do rogu";
        releaseKeys0();
        walkUntilWall(180, 0, -1);
        walkUntilWall(90, -1, 0);
    }

    private void releaseKeys0() { run(this::releaseKeys); }

    private void walkUntilWall(float yaw, int dx, int dz) {
        turn(yaw, 0, 1);
        waitTicks(2);
        resetBox();
        key(mc.options.keyUp, true);
        Vec3 last = get(() -> player().position());
        for (int i = 0, stuck = 0; i < 200 && stuck < 8 && !atLimit(dx, dz); i++) {
            turn(yaw, 0, 1);
            waitTicks(1);
            Vec3 now = get(() -> player().position());
            stuck = Math.abs(now.x - last.x) + Math.abs(now.z - last.z) < 0.02 ? stuck + 1 : 0;
            last = now;
        }
        key(mc.options.keyUp, false);
        waitTicks(3);
    }

    // ---------- etap 3: kopanie w górę (yaw -90) ----------
    private void macro2() {
        status = "Kopanie (etap 2)";
        turn(-90, -90, 1);
        warmup();
        lastCount = count();
        resetBox();
        // yaw -90: "przód" to wschód (+X), "prawo" to +Z
        KeyMapping k = mc.options.keyUp;
        int sideDir = 1;
        while (true) {
            lane(k, k == mc.options.keyUp ? 1 : -1, -90, -90, false);
            if (atLimit(0, sideDir)) sideDir = -sideDir; // koniec obszaru: wracamy pasami
            stepSide(sideDir);
            k = k == mc.options.keyUp ? mc.options.keyDown : mc.options.keyUp;
        }
    }

    private void stepSide(int dir) {
        int width = AutoKopanie.config.laneWidth;
        double target = feet().getZ() + 0.5 + dir * width;
        KeyMapping go = dir > 0 ? mc.options.keyRight : mc.options.keyLeft;
        key(go, true);
        for (int i = 0; i < 6 * width && (target - get(() -> player().getZ())) * dir > 0.5; i++) waitTicks(1);
        key(go, false);
        for (int i = 0; i < 4; i++) {
            double off = target - get(() -> player().getZ());
            if (Math.abs(off) <= 0.16) break;
            KeyMapping nudge = off > 0 ? mc.options.keyRight : mc.options.keyLeft;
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
        float yaw = get(() -> player().getYRot()), pitch = get(() -> player().getXRot());
        waitTicks(20);
        command(c.cmdSetHome, 40);
        command(c.cmdPlot, 20);
        unloadToChests();
        waitTicks(25);
        command(c.cmdHome, 100);
        key(mc.options.keyUp, true); // 1 tick do przodu po teleporcie, jak w skrypcie
        waitTicks(1);
        key(mc.options.keyUp, false);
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
            return found;
        });
    }

    private void unloadToChests() {
        waitTicks(15);
        List<BlockPos> chests = findChests();
        if (chests.isEmpty()) { say("Brak skrzyń " + AutoKopanie.config.chestBlock); return; }
        boolean triedEc = false;
        int opens = 0;
        for (BlockPos chest : chests) {
            if (opens >= 120) break;
            if (System.currentTimeMillis() - cooldowns.getOrDefault(chest, 0L) < chestCooldown()) continue;
            if (count() == 0) {
                if (triedEc || !pullFromEnderChest()) break;
                triedEc = true;
            }
            opens++;
            if (!goToChest(chest)) {
                say("Nie mogę dojść do skrzyni " + chest.toShortString() + ", pomijam");
                notice("§eSkrzynia niedostępna, pomijam");
                cooldowns.put(chest, System.currentTimeMillis() - chestCooldown() + 60_000); // ponów za minutę
                continue;
            }
            for (int i = 0; i < 7; i++) { lookAt(chest, 0.3f); waitTicks(1); }
            AbstractContainerMenu m = null;
            for (int attempt = 0; attempt < 2 && m == null; attempt++) {
                run(() -> mc.gameMode.useItemOn(player(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false)));
                m = waitContainer(30);
            }
            if (m != null) {
                AbstractContainerMenu menu = m;
                int playerStart = get(() -> menu.slots.size()) - 36;
                int before = count();
                quickMove(menu, playerStart, playerStart + 36);
                if (count() < before) triedEc = false;
                close();
            }
            // cooldown także dla sąsiednich połówek podwójnej skrzyni
            long now = System.currentTimeMillis() - (m == null ? chestCooldown() - 60_000 : 0); // nieotwartą ponów za minutę
            cooldowns.put(chest, now);
            for (Direction d : Direction.values()) cooldowns.put(chest.relative(d), now);
        }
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
            for (BlockPos step : path) {
                if (!walkStep(step)) { ok = false; break; }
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

    private boolean walkStep(BlockPos step) {
        double x = step.getX() + 0.5, z = step.getZ() + 0.5;
        for (int i = 0; i < 30; i++) {
            Vec3 now = get(() -> player().position());
            double dist = Math.hypot(x - now.x, z - now.z);
            if (dist <= 0.3 && Math.abs(now.y - step.getY()) < 0.8) return true;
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
