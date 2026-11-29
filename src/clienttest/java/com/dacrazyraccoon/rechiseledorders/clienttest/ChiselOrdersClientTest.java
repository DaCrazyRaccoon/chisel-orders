package com.dacrazyraccoon.rechiseledorders.clienttest;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;

import com.dacrazyraccoon.rechiseledorders.ChiselEncoding;
import com.dacrazyraccoon.rechiseledorders.ChiselOrderHolder;
import com.dacrazyraccoon.rechiseledorders.ChiselRules;
import com.dacrazyraccoon.rechiseledorders.ItemKey;
import com.dacrazyraccoon.rechiseledorders.OrdersConfig;
import com.dacrazyraccoon.rechiseledorders.client.ChiselOrderClient;
import com.dacrazyraccoon.rechiseledorders.client.ChiselOrderRecipe;
import com.dacrazyraccoon.rechiseledorders.compat.jei.ChiselOrdersJEIPlugin;
import com.dacrazyraccoon.rechiseledorders.core.JobLedger;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.stockTicker.CraftableBigItemStack;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts.CraftingEntry;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipeManager;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.jemi.JemiRecipe;
import dev.emi.emi.registry.EmiRecipeFiller;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * DEV ONLY automated test you can watch (never shipped). Opens a flat creative world, builds a row of
 * labelled Mechanical Chisel setups in front of the player (creative motor + chisel + packager on top), feeds
 * them real Create packages through the real Packager, and checks exactly what comes out. Then it builds a
 * small Stock Keeper network, presses "+" through JEI and through EMI, sends the order and checks the chisel
 * made exactly what was ordered. Report: run-test/rechiseledorders-test-report.txt.
 */
@Mod(value = "rechiseledorders_clienttest", dist = Dist.CLIENT)
public final class ChiselOrdersClientTest {

    private static final Logger LOG = LogUtils.getLogger();
    private static final int GRACE = 100;

    private record Step(int delay, Runnable action) {
    }

    /** A step that repeats until its condition holds (or it times out). */
    private record WaitStep(String what, BooleanSupplier done, int timeoutTicks) {
    }

    /** One chisel setup. All fields except the name are touched on the server thread only. */
    private static final class Lane {
        final String name;
        final BlockPos chisel;
        final BlockPos packager;
        final Deque<ItemStack> pending = new ArrayDeque<>();
        final List<long[]> scheduledAt = new ArrayList<>();
        final List<Runnable> scheduled = new ArrayList<>();
        final Map<Item, Integer> tally = new HashMap<>();
        final Map<BlockPos, Long> depotSince = new HashMap<>();
        /** Repackager line (lane M): barrel below a repackager; its boxes go into the chisel like a belt/funnel. */
        BlockPos repackager;
        /** Boxes put straight into the chisel's inventory (like a belt or funnel would). */
        final Deque<ItemStack> intoChisel = new ArrayDeque<>();
        final Map<Item, Integer> boxedItems = new HashMap<>();
        int markedItemsSeen;
        /** Per Repackager box: its items, then ':' and its chisel jobs. */
        final List<String> boxSummaries = new ArrayList<>();
        /** Most different orders the chisel held at once, and how often it refused a waiting package. */
        int maxOrdersAtOnce;
        /** Output items that carried components beyond the item's defaults. */
        int nonPlainOutputs;
        /** A storage packager whose boxes are carried to this lane's packager (like a frogport). */
        BlockPos feeder;
        /** Mechanical Saw lane (R..W) instead of a Mechanical Chisel lane. */
        boolean saw;
        int refusals;
        volatile boolean finished;

        Lane(String name, BlockPos chisel) {
            this.name = name;
            this.chisel = chisel;
            this.packager = chisel.above();
        }

        AABB area() {
            return new AABB(chisel.getX() - 1, chisel.getY() - 1, chisel.getZ() - 3,
                    chisel.getX() + 2, chisel.getY() + 3, chisel.getZ() + 4);
        }

        int total() {
            int n = 0;
            for (int c : tally.values())
                n += c;
            return n;
        }
    }

    private final Deque<Object> steps = new ArrayDeque<>();
    private final List<String> report = new ArrayList<>();
    private final List<Lane> lanes = new CopyOnWriteArrayList<>();
    private int wait;
    private int waited;
    private boolean worldRequested;
    private boolean started;
    private boolean finished;
    private int stopIn = -1;
    private int pass;
    private int fail;

    private BlockPos origin;
    private Item wool;
    private Item woolA;
    private Item woolB;
    private Item woolScaled;
    private Item zinc;
    private Item step;
    private Item panel;
    private Item alloy;
    private Item shaft;
    private Lane sawE2e;

    // stock keeper end-to-end setup
    private BlockPos storageChest;
    private BlockPos storagePackager;
    private BlockPos stockLink;
    private BlockPos ticker;
    private BlockPos burner;
    private Lane e2e;

    public ChiselOrdersClientTest() {
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static MinecraftServer server() {
        return mc().getSingleplayerServer();
    }

    private static ServerLevel level() {
        return server().overworld();
    }

    private static <T> T onServer(Supplier<T> action) {
        return server().submit(action).join();
    }

    private static void onServer(Runnable action) {
        server().submit(action).join();
    }

    // ------------------------------------------------------------------ driver

    private void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = mc();
        if (stopIn >= 0) {
            if (stopIn-- == 0)
                mc.stop();
            return;
        }
        if (!worldRequested) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardingAccessibilityFinished();
                mc.setScreen(new TitleScreen(true));
                return;
            }
            if (mc.screen instanceof TitleScreen title && mc.getOverlay() == null) {
                worldRequested = true;
                mc.options.pauseOnLostFocus = false;
                String name = "chisel_orders_test_" + System.currentTimeMillis();
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                        rules, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                        ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                        title);
            }
            return;
        }
        if (!started) {
            if (mc.player != null && mc.level != null && server() != null && mc.screen == null) {
                started = true;
                wait = 40;
                buildPlan();
            }
            return;
        }
        if (finished)
            return;
        if (wait > 0) {
            wait--;
            return;
        }
        Object next = steps.peek();
        if (next == null) {
            finish();
            return;
        }
        try {
            if (next instanceof WaitStep w) {
                if (w.done().getAsBoolean()) {
                    steps.poll();
                    waited = 0;
                } else if (++waited > w.timeoutTicks()) {
                    steps.poll();
                    waited = 0;
                    check(w.what(), false, "timed out after " + w.timeoutTicks() + " ticks");
                }
                return;
            }
            steps.poll();
            ((Step) next).action().run();
        } catch (Throwable t) {
            check("step ran without exception", false, t.toString());
            LOG.error("[CHISEL TEST] step failed", t);
        }
        Object after = steps.peek();
        wait = after instanceof Step s ? s.delay() : 0;
    }

    /** Server thread: deliver queued boxes, run scheduled actions, collect what the chisels output. */
    private void onServerTick(ServerTickEvent.Post event) {
        if (lanes.isEmpty())
            return;
        ServerLevel level = event.getServer().overworld();
        long now = level.getGameTime();
        for (Lane lane : lanes) {
            for (int i = 0; i < lane.scheduled.size(); i++) {
                if (lane.scheduledAt.get(i)[0] <= now && lane.scheduledAt.get(i)[1] == 0) {
                    lane.scheduledAt.get(i)[1] = 1;
                    lane.scheduled.get(i).run();
                }
            }
            if (lane.repackager != null) {
                IItemHandler out = level.getCapability(Capabilities.ItemHandler.BLOCK, lane.repackager, null);
                if (out != null) {
                    ItemStack box = out.extractItem(0, 1, false);
                    if (!box.isEmpty()) {
                        for (ItemStack inside : com.simibubi.create.foundation.item.ItemHelper.getNonEmptyStacks(PackageItem.getContents(box))) {
                            lane.boxedItems.merge(inside.getItem(), inside.getCount(), Integer::sum);
                            if (ChiselEncoding.isMarked(inside))
                                lane.markedItemsSeen++;
                        }
                        StringBuilder sum = new StringBuilder();
                        for (ItemStack inside : com.simibubi.create.foundation.item.ItemHelper.getNonEmptyStacks(PackageItem.getContents(box)))
                            sum.append(BuiltInRegistries.ITEM.getKey(inside.getItem()).getPath()).append('=').append(inside.getCount()).append(' ');
                        sum.append(':');
                        for (JobLedger.JobSpec<ItemKey> job : ChiselEncoding.decodeAll(PackageItem.getOrderContext(box)))
                            if (!job.input().equals(job.target()))
                                sum.append(BuiltInRegistries.ITEM.getKey(job.target().prototype().getItem()).getPath()).append('=').append(job.count()).append(' ');
                        lane.boxSummaries.add(sum.toString().trim());
                        lane.intoChisel.add(box);
                    }
                }
            }
            if (!lane.intoChisel.isEmpty()) {
                IItemHandler chiselInv = level.getCapability(Capabilities.ItemHandler.BLOCK, lane.chisel, Direction.NORTH);
                if (chiselInv != null) {
                    if (chiselInv.insertItem(0, lane.intoChisel.peek().copy(), false).isEmpty())
                        lane.intoChisel.poll();
                    else
                        lane.refusals++;
                }
            }
            {
                java.util.Set<Integer> orders = new java.util.HashSet<>();
                JobLedger<ItemKey> here = level.getBlockEntity(lane.chisel) instanceof ChiselOrderHolder h
                        ? h.rechiseledorders$orders().ledger() : new JobLedger<>();
                for (JobLedger.Entry<ItemKey> e : here.buffer())
                    orders.add(e.orderId);
                lane.maxOrdersAtOnce = Math.max(lane.maxOrdersAtOnce, orders.size());
            }
            if (!lane.pending.isEmpty()) {
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, lane.packager, Direction.UP);
                if (handler != null) {
                    ItemStack box = lane.pending.peek();
                    if (handler.insertItem(0, box.copy(), false).isEmpty())
                        lane.pending.poll();
                }
            }
            for (BlockPos depot : new BlockPos[]{lane.chisel.north(), lane.chisel.south()}) {
                IItemHandler held = level.getCapability(Capabilities.ItemHandler.BLOCK, depot, null);
                if (held == null || held.getStackInSlot(0).isEmpty()) {
                    lane.depotSince.remove(depot);
                    continue;
                }
                // leave it on the depot for a moment so you can see it, then count it
                long since = lane.depotSince.computeIfAbsent(depot, k -> now);
                if (now - since < 15)
                    continue;
                ItemStack taken = held.extractItem(0, 64, false);
                if (!taken.isEmpty()) {
                    lane.tally.merge(taken.getItem(), taken.getCount(), Integer::sum);
                    if (!ItemStack.isSameItemSameComponents(taken, new ItemStack(taken.getItem())))
                        lane.nonPlainOutputs += taken.getCount();
                }
                lane.depotSince.remove(depot);
            }
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, lane.area())) {
                if (item.getAge() < 30 || !item.isAlive())
                    continue;
                lane.tally.merge(item.getItem().getItem(), item.getItem().getCount(), Integer::sum);
                item.discard();
            }
        }
        for (Lane lane : lanes) {
            if (lane.feeder == null)
                continue;
            IItemHandler out = level.getCapability(Capabilities.ItemHandler.BLOCK, lane.feeder, null);
            if (out != null) {
                ItemStack box = out.extractItem(0, 1, false);
                if (!box.isEmpty())
                    lane.pending.add(box);
            }
        }
        // the end-to-end network: carry boxes from the storage packager to the chisel lane (like a frogport)
        if (e2e != null && storagePackager != null) {
            IItemHandler out = level.getCapability(Capabilities.ItemHandler.BLOCK, storagePackager, null);
            if (out != null) {
                ItemStack box = out.extractItem(0, 1, false);
                if (!box.isEmpty())
                    ("saw".equals(PackageItem.getAddress(box)) && sawE2e != null ? sawE2e : e2e).pending.add(box);
            }
        }
    }

    private void step(int delay, Runnable action) {
        steps.add(new Step(delay, action));
    }

    private void waitFor(String what, BooleanSupplier done, int timeoutTicks) {
        steps.add(new WaitStep(what, done, timeoutTicks));
    }

    // ------------------------------------------------------------------ plan

    private void buildPlan() {
        OrdersConfig.graceOverride = GRACE;
        origin = mc().player.blockPosition().offset(0, 0, 10);
        wool = Items.BLACK_WOOL;
        woolA = item("chipped", "barky_black_wool");
        woolB = item("chipped", "knitted_black_wool");
        woolScaled = item("chipped", "scaled_black_wool");
        zinc = item("create", "zinc_ingot");
        step = item("create", "copycat_step");
        panel = item("create", "copycat_panel");
        alloy = item("create", "andesite_alloy");
        shaft = item("create", "shaft");

        step(0, () -> {
            check("chipped wool variants are installed", woolA != Items.AIR && woolB != Items.AIR, woolA + ", " + woolB);
            ChiselingRecipeManager manager = ChiselingRecipeManager.get(false);
            check("black wool -> barky black wool is a valid chisel job",
                    ChiselRules.isValidTarget(manager, wool, woolA), "");
            check("black wool -> diamond block is NOT a valid chisel job",
                    !ChiselRules.isValidTarget(manager, wool, Items.DIAMOND_BLOCK), "");
            boolean sawRules = onServer(() -> com.dacrazyraccoon.rechiseledorders.SawRules.isValid(level(), zinc, step)
                    && com.dacrazyraccoon.rechiseledorders.SawRules.isValid(level(), alloy, shaft)
                    && !com.dacrazyraccoon.rechiseledorders.SawRules.isValid(level(), wool, woolA));
            check("saw jobs: zinc -> copycat step (stonecutting) and alloy -> shaft (sawing) valid, wool -> barky not", sawRules, "");
            buildLanes();
            placeCamera();
        });
        step(30, () -> shot("01_setups_built"));
        step(5, this::startScenarios);
        step(1, this::simulateCheck);

        // Scenario timing checks while things run
        step(60, () -> {
            Lane g = lane("G");
            boolean waiting = onServer(() -> g.total() == 0 && ledger(g).bufferedCount() == 2);
            check("G: items without their job list wait during the grace period", waiting,
                    onServer(() -> "out=" + g.tally + " buffered=" + ledger(g).bufferedCount()));
        });
        step(1, () -> shot("02_chisels_working"));

        buildStockKeeperPlan();

        waitFor("all chisel setups finished", this::allLanesFinished, 20 * 90);
        step(5, this::checkLanes);
        step(10, () -> shot("04_done"));
    }

    // ------------------------------------------------------------------ lanes

    private void buildLanes() {
        String[][] names = {
                {"A", "Two variants", "same source"},
                {"B", "Job list", "arrives last"},
                {"C", "Job list sent", "twice"},
                {"D", "Extra items", "pass through"},
                {"E", "Plain package", "unchanged"},
                {"F", "Invalid job", "wool unchanged"},
                {"G", "No job list", "times out"},
                {"H", "Break chisel", "drops buffer"},
                {"I", "Save + load", "keeps jobs"},
                {"J", "Simulate", "changes nothing"},
                {"K", "Stock Keeper", "JEI + EMI"},
                {"L", "Chiseled back", "to original"},
                {"M", "Repackager", "box into chisel"},
                {"N", "Plain box", "into chisel"},
                {"O", "Two orders", "one at a time"},
                {"P", "Forged target", "comes out plain"},
                {"Q", "Factory Gauge", "barky from wool"},
                {"R", "Saw order", "steps + panels"},
                {"S", "Saw order", "alloy -> shafts"},
                {"T", "Chisel jobs", "saw unchanged"},
                {"U", "Plain box", "into saw"},
                {"V", "Saw gauge", "steps from zinc"},
                {"W", "Stock Keeper", "saw JEI + EMI"},
        };
        java.util.Set<String> sawLanes = java.util.Set.of("R", "S", "T", "U", "V", "W");
        int chiselCount = (int) java.util.Arrays.stream(names).filter(n -> !sawLanes.contains(n[0])).count();
        int sawCount = names.length - chiselCount;
        onServer(() -> {
            ServerLevel level = level();
            for (int i = 0; i < names.length; i++) {
                boolean isSaw = sawLanes.contains(names[i][0]);
                // saw lanes are a second row behind the chisels
                BlockPos chisel = isSaw ? origin.offset((i - chiselCount - sawCount / 2) * 4, 0, 16)
                        : origin.offset((i - chiselCount / 2) * 4, 0, 0);
                Lane lane = new Lane(names[i][0], chisel);
                lane.saw = isSaw;
                level.setBlock(chisel.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                level.setBlock(chisel.west().below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                BlockState chiselState = block(isSaw ? "create" : "rechiseledcreate", isSaw ? "mechanical_saw" : "mechanical_chisel").defaultBlockState()
                        .setValue(DirectionalKineticBlock.FACING, Direction.UP)
                        .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true);
                level.setBlock(chisel, chiselState, 3);
                level.setBlock(chisel.west(), block("create", "creative_motor").defaultBlockState()
                        .setValue(DirectionalKineticBlock.FACING, Direction.EAST), 3);
                if (level.getBlockEntity(chisel.west()) instanceof CreativeMotorBlockEntity motor)
                    motor.generatedSpeed.setValue(64);
                level.setBlock(lane.packager, withProperty(block("create", "packager").defaultBlockState(), "facing", "up"), 3);
                // Output goes onto a depot on each side, like a real build (belt/depot). Loose items dropped on
                // the ground can land back on top of the chisel and get chiseled again.
                level.setBlock(chisel.north(), block("create", "depot").defaultBlockState(), 3);
                level.setBlock(chisel.south(), block("create", "depot").defaultBlockState(), 3);
                BlockPos sign = chisel.offset(1, 0, -3);
                level.setBlock(sign, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8), 3);
                if (level.getBlockEntity(sign) instanceof SignBlockEntity s) {
                    SignText text = new SignText()
                            .setMessage(0, Component.literal(names[i][0]))
                            .setMessage(1, Component.literal(names[i][1]))
                            .setMessage(2, Component.literal(names[i][2]));
                    s.setText(text, true);
                }
                if (names[i][0].equals("M")) {
                    BlockPos barrel = chisel.east();
                    level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
                    lane.repackager = barrel.above();
                    // facing up: it repackages what is in the block below it (the barrel)
                    level.setBlock(lane.repackager, withProperty(block("create", "repackager").defaultBlockState(), "facing", "up"), 3);
                    // like a packager, a repackager only works while it has a redstone signal
                    level.setBlock(lane.repackager.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                }
                lanes.add(lane);
            }
        });
        e2e = lane("K");
        sawE2e = lane("W");
        buildGaugeSetup(lane("Q"), wool, 4, woolA, 4, 16);
        buildGaugeSetup(lane("V"), zinc, 1, step, 4, 8);
    }

    /**
     * Q: a real Factory Gauge for barky black wool, fed by a black wool gauge, on its own little network
     * (chest with black wool + packager + Stock Link). The gauge's own request must make exactly barky wool.
     */
    private void buildGaugeSetup(Lane q, Item inItem, int inAmount, Item outItem, int outAmount, int stocked) {
        onServer(() -> {
            ServerLevel level = level();
            BlockPos base = q.chisel.offset(0, 0, 6);
            BlockPos chest = base.south();
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            if (level.getBlockEntity(chest) instanceof ChestBlockEntity c)
                c.setItem(0, new ItemStack(inItem, stocked));
            level.setBlock(base, withProperty(block("create", "packager").defaultBlockState(), "facing", "north"), 3);
            level.setBlock(base.above(), withProperty(block("create", "stock_link").defaultBlockState(), "face", "floor"), 3);
            q.feeder = base;
            java.util.UUID network = com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour.get(level, base.above(),
                    com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.TYPE).freqId;

            // two gauges on a little wall next to the chest
            BlockPos wall = base.offset(2, 0, 1);
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(wall.above(), Blocks.STONE.defaultBlockState(), 3);
            BlockState gauge = withProperty(withProperty(block("create", "factory_gauge").defaultBlockState(), "face", "wall"), "facing", "north");
            BlockPos inPos = wall.north();
            BlockPos outPos = wall.above().north();
            level.setBlock(inPos, gauge, 3);
            level.setBlock(outPos, gauge, 3);
            var slot = com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlock.PanelSlot.TOP_LEFT;
            var inPanel = new com.simibubi.create.content.logistics.factoryBoard.FactoryPanelPosition(inPos, slot);
            var outPanel = new com.simibubi.create.content.logistics.factoryBoard.FactoryPanelPosition(outPos, slot);
            for (var pp : List.of(inPanel, outPanel)) {
                var be = (com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity) level.getBlockEntity(pp.pos());
                be.addPanel(pp.slot(), network);
                be.panels.get(pp.slot()).setFilter(new ItemStack(pp == inPanel ? inItem : outItem));
                be.notifyUpdate();
            }
            var out = com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour.at(level, outPanel);
            out.addConnection(inPanel);
            out.targetedBy.get(inPanel).amount = inAmount;
            out.recipeOutput = outAmount;
            out.recipeAddress = "chisel";
            out.count = outAmount;
            out.upTo = true;
            out.blockEntity.notifyUpdate();
            return null;
        });
        expect(q, Map.of(outItem, outAmount));
    }

    private void placeCamera() {
        onServer(() -> {
            ServerPlayer player = server().getPlayerList().getPlayers().get(0);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            Vec3 eye = Vec3.atCenterOf(origin.offset(0, 7, -11));
            player.teleportTo(level(), eye.x, eye.y, eye.z, 0, 32);
        });
        mc().player.getAbilities().flying = true;
        mc().options.hideGui = false;
    }

    private void startScenarios() {
        onServer(() -> {
            long now = level().getGameTime();
            // A: two variants of the same source in one order; the second box carries no job list
            Lane a = lane("A");
            int idA = 1001;
            PackageOrderWithCrafts ctxA = context(wool, 5, woolA, 3, woolB, 2);
            a.pending.add(orderBox(idA, ctxA, wool, 4));
            a.pending.add(orderBox(idA, null, wool, 1));
            expect(a, Map.of(woolA, 3, woolB, 2));

            // B: the box with the job list arrives after another box of the same order
            Lane b = lane("B");
            b.pending.add(orderBox(1002, null, wool, 3));
            schedule(b, now + 50, () -> b.pending.add(orderBox(1002, context(wool, 5, woolA, 5), wool, 2)));
            expect(b, Map.of(woolA, 5));

            // C: the same job list on two boxes (Create copies it onto every box of the first request)
            Lane c = lane("C");
            PackageOrderWithCrafts ctxC = context(wool, 4, woolA, 2, woolB, 2);
            c.pending.add(orderBox(1003, ctxC, wool, 2));
            c.pending.add(orderBox(1003, ctxC, wool, 2));
            expect(c, Map.of(woolA, 2, woolB, 2));

            // D: more wool than the jobs need: the rest comes out unchanged
            Lane d = lane("D");
            d.pending.add(orderBox(1004, context(wool, 3, woolA, 2), wool, 3));
            expect(d, Map.of(woolA, 2, wool, 1));

            // E: a plain package (no order) behaves like before: chiseled normally, nothing buffered
            Lane e = lane("E");
            e.pending.add(PackageItem.containing(List.of(new ItemStack(wool, 1))));

            // F: an invalid job (wool -> diamond block) is ignored; the wool of that chisel order comes out unchanged
            Lane f = lane("F");
            f.pending.add(orderBox(1006, context(wool, 2, Items.DIAMOND_BLOCK, 2), wool, 2));
            expect(f, Map.of(wool, 2));

            // G: no job list ever arrives: after the grace period the wool is chiseled normally
            Lane g = lane("G");
            g.pending.add(orderBox(1007, null, wool, 2));

            // H: breaking the chisel drops the waiting wool
            Lane h = lane("H");
            h.pending.add(orderBox(1008, null, wool, 4));
            schedule(h, now + 40, () -> level().destroyBlock(h.chisel, true));

            // I: save + load the chisel while wool waits, then the job list arrives
            Lane i = lane("I");
            i.pending.add(orderBox(1009, null, wool, 3));
            schedule(i, now + 30, () -> {
                BlockEntity be = level().getBlockEntity(i.chisel);
                String before = ledgerInfo(i) + " speed=" + ((com.simibubi.create.content.kinetics.base.KineticBlockEntity) be).getSpeed();
                var tag = be.saveWithFullMetadata(level().registryAccess());
                ledger(i).clear();
                be.loadWithComponents(tag, level().registryAccess());
                report.add("INFO I: before save " + before + " | after load " + ledgerInfo(i) + " speed="
                        + ((com.simibubi.create.content.kinetics.base.KineticBlockEntity) be).getSpeed()
                        + " tagHasOrders=" + tag.contains("RechiseledOrders"));
                check("I: the chisel's saved data contains the waiting order", tag.contains("RechiseledOrders"), "");
                check("I: loading restores the 3 waiting wool", ledger(i).bufferedCount() == 3, ledgerInfo(i));
                // reloading a kinetic block in place drops it from its network; re-place the motor like a
                // chunk load would reconnect it
                level().setBlock(i.chisel.west(), Blocks.AIR.defaultBlockState(), 3);
            });
            schedule(i, now + 32, () -> {
                level().setBlock(i.chisel.west(), block("create", "creative_motor").defaultBlockState()
                        .setValue(DirectionalKineticBlock.FACING, Direction.EAST), 3);
                if (level().getBlockEntity(i.chisel.west()) instanceof CreativeMotorBlockEntity motor)
                    motor.generatedSpeed.setValue(64);
            });
            schedule(i, now + 45, () -> i.pending.add(orderBox(1009, context(wool, 4, woolA, 4), wool, 1)));
            expect(i, Map.of(woolA, 4));

            // L: chiseled wool ordered back into plain black wool
            Lane l = lane("L");
            l.pending.add(orderBox(1011, context(woolA, 2, wool, 2), woolA, 2));
            expect(l, Map.of(wool, 2));

            // M: an order that arrived in two fragments (job list on the first) lands in a barrel (as from a
            // frogport); the Repackager merges it and its box goes into the chisel, which opens it
            Lane m = lane("M");
            if (level().getBlockEntity(m.repackager.below()) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel) {
                ItemStack first = PackageItem.containing(List.of(new ItemStack(wool, 3)));
                PackageItem.setOrder(first, 1012, 0, true, 0, false, context(wool, 6, woolA, 3, woolB, 2));
                ItemStack second = PackageItem.containing(List.of(new ItemStack(wool, 3)));
                PackageItem.setOrder(second, 1012, 0, true, 1, true, null);
                barrel.setItem(0, second);
                barrel.setItem(1, first);
            }
            expect(m, Map.of(woolA, 3, woolB, 2, wool, 1)); // the 1 extra wool comes out unchanged

            // O: two separate orders (as from a Repackager: one package per recipe) queued on the same belt.
            // The chisel finishes the first before it takes the second.
            Lane o = lane("O");
            o.intoChisel.add(orderBox(1013, context(wool, 3, woolA, 3), wool, 3));
            o.intoChisel.add(orderBox(1014, context(wool, 2, woolB, 2), wool, 2));
            expect(o, Map.of(woolA, 3, woolB, 2));

            // P: a modified client sends a job whose target carries a custom name and an enchantment glint.
            // The chisel must make plain barky black wool.
            Lane pl = lane("P");
            ItemStack forged = new ItemStack(woolA);
            forged.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Forged"));
            forged.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            List<CraftingEntry> forgedJobs = List.of(ChiselEncoding.encode(new ItemStack(wool), forged, 2));
            pl.pending.add(orderBox(1015, new PackageOrderWithCrafts(
                    new PackageOrder(List.of(new BigItemStack(new ItemStack(wool), 2))), forgedJobs), wool, 2));
            expect(pl, Map.of(woolA, 2));

            // N: a plain package (no order) put into the chisel is opened and chiseled normally
            Lane n = lane("N");
            n.intoChisel.add(PackageItem.containing(List.of(new ItemStack(wool, 2))));

            // R: saw order, two stonecutting results from the same source (zinc -> copycat steps + panels)
            Lane r = lane("R");
            r.pending.add(orderBox(2001, context(zinc, 3, step, 2, panel, 1), zinc, 3));
            expect(r, Map.of(step, 8, panel, 4));

            // S: saw order for a Create sawing recipe (andesite alloy -> 6 shafts)
            Lane s = lane("S");
            s.pending.add(orderBox(2002, context(alloy, 1, shaft, 1), alloy, 1));
            expect(s, Map.of(shaft, 6));

            // T: an order with chisel jobs that lands on a saw: the saw does not take it over (Create as usual)
            Lane t = lane("T");
            t.pending.add(orderBox(2003, context(wool, 1, woolA, 1), wool, 1));
            expect(t, Map.of(wool, 1));

            // U: a plain package put into the saw: Create's own behaviour (the saw opens it, zinc passes)
            Lane u = lane("U");
            u.intoChisel.add(PackageItem.containing(List.of(new ItemStack(zinc, 2))));
            expect(u, Map.of(zinc, 2));
            expect(lane("W"), Map.of(step, 8, panel, 4)); // filled by the Stock Keeper saw order
            return null;
        });
    }

    /** J: a simulated unwrap (Create always asks first) must not record anything. */
    private void simulateCheck() {
        Lane j = lane("J");
        String result = onServer(() -> {
            ItemStack box = orderBox(1010, context(wool, 2, woolA, 2), wool, 2);
            ItemStack before = box.copy();
            PackagerBlockEntity packager = (PackagerBlockEntity) level().getBlockEntity(j.packager);
            boolean accepted = packager.unwrapBox(box, true);
            JobLedger<ItemKey> l = ledger(j);
            boolean clean = l.isEmpty() && l.knownOrders().isEmpty() && ItemStack.matches(before, box);
            return accepted + "/" + clean;
        });
        check("J: simulated unwrap says yes but records nothing", "true/true".equals(result), result);
        onServer(() -> j.finished = true);
    }

    private final Map<String, Map<Item, Integer>> expected = new HashMap<>();

    private void expect(Lane lane, Map<Item, Integer> out) {
        expected.put(lane.name, out);
    }

    private boolean allLanesFinished() {
        return onServer(() -> {
            boolean all = true;
            for (Lane lane : lanes) {
                if (lane.finished)
                    continue;
                boolean done = switch (lane.name) {
                    case "E" -> lane.total() >= 1 && chiselIdle(lane);
                    case "N" -> lane.total() >= 2 && ledger(lane).isEmpty() && chiselIdle(lane) && lane.intoChisel.isEmpty();
                    case "G" -> lane.total() >= 2 && ledger(lane).isEmpty() && chiselIdle(lane);
                    case "H" -> lane.tally.getOrDefault(wool, 0) >= 4;
                    case "J" -> true;
                    case "K" -> lane.total() >= 7 && chiselIdle(lane);
                    default -> {
                        Map<Item, Integer> want = expected.get(lane.name);
                        int need = want.values().stream().mapToInt(Integer::intValue).sum();
                        yield lane.total() >= need && chiselIdle(lane);
                    }
                };
                if (done)
                    lane.finished = true;
                else
                    all = false;
            }
            return all;
        });
    }

    private boolean chiselIdle(Lane lane) {
        BlockEntity be = level().getBlockEntity(lane.chisel);
        return be instanceof ChiselOrderHolder c
                && c.rechiseledorders$inventory().isEmpty() && lane.pending.isEmpty() && lane.intoChisel.isEmpty();
    }

    private void checkLanes() {
        onServer(() -> {
            for (Lane lane : lanes) {
                BlockEntity be = level().getBlockEntity(lane.chisel);
                if (be instanceof ChiselOrderHolder c && be instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity kbe)
                    report.add("INFO " + lane.name + ": speed=" + kbe.getSpeed() + " slot0=" + c.rechiseledorders$inventory().getStackInSlot(0) + " slot1="
                            + c.rechiseledorders$inventory().getStackInSlot(1) + " remaining=" + c.rechiseledorders$inventory().remainingTime + " pending boxes="
                            + lane.pending.size() + " out=" + names(lane.tally) + " " + ledgerInfo(lane));
            }
            for (Lane lane : lanes) {
                Map<Item, Integer> want = expected.get(lane.name);
                if (want != null) {
                    String machine = lane.saw ? "saw" : "chisel";
                    check(lane.name + ": " + machine + " made exactly " + names(want), lane.tally.equals(want), names(lane.tally));
                    check(lane.name + ": nothing left waiting in the " + machine, ledger(lane).isEmpty(), ledgerInfo(lane));
                }
            }
            Lane plain = lane("E");
            check("E: plain package (no order) chiseled normally like before (1 variant out)",
                    plain.total() == 1 && !plain.tally.containsKey(wool), names(plain.tally));
            check("E: nothing was buffered for a plain package", ledger(plain).isEmpty() && ledger(plain).knownOrders().isEmpty(), ledgerInfo(plain));
            for (String n : List.of("G")) {
                Lane lane = lane(n);
                boolean ok = lane.total() == 2 && !lane.tally.containsKey(wool) && !lane.tally.containsKey(Items.DIAMOND_BLOCK);
                check(n + ": wool was chiselled normally (2 variants out, no wool, no diamond)", ok, names(lane.tally));
                check(n + ": nothing left waiting in the chisel", ledger(lane).isEmpty(), ledgerInfo(lane));
            }
            Lane m = lane("M");
            check("M: the Repackager boxes held exactly the 6 ordered wool (no extra pattern box)",
                    m.boxedItems.equals(Map.of(wool, 6)) && m.markedItemsSeen == 0,
                    names(m.boxedItems) + " marked=" + m.markedItemsSeen);
            java.util.Set<String> boxSet = new java.util.HashSet<>(m.boxSummaries);
            check("M: Repackager made one package per recipe (3 wool -> barky, 2 wool -> knitted) + 1 leftover box",
                    m.boxSummaries.size() == 3 && boxSet.contains("black_wool=3 :barky_black_wool=3")
                            && boxSet.contains("black_wool=2 :knitted_black_wool=2") && boxSet.contains("black_wool=1 :"),
                    String.valueOf(m.boxSummaries));
            Lane forgedLane = lane("P");
            check("P: forged target components were ignored (every output is a plain item)",
                    forgedLane.nonPlainOutputs == 0 && forgedLane.total() == 2, "nonPlain=" + forgedLane.nonPlainOutputs);
            Lane o = lane("O");
            check("O: the second order's package waited outside until the first order was done",
                    o.maxOrdersAtOnce == 1 && o.refusals > 0, "maxOrdersAtOnce=" + o.maxOrdersAtOnce + " refusals=" + o.refusals);
            Lane n = lane("N");
            check("N: plain package put into the chisel was opened and chiseled normally (2 variants, no wool)",
                    n.total() == 2 && !n.tally.containsKey(wool), names(n.tally));
            expected.put("W", Map.of(step, 8, panel, 4));
            Lane tl = lane("T");
            check("T: the saw did not take over an order without saw jobs", ledger(tl).knownOrders().isEmpty(), ledgerInfo(tl));
            Lane w = lane("W");
            check("W: Stock Keeper saw order made exactly 8 copycat steps + 4 copycat panels",
                    w.tally.equals(Map.of(step, 8, panel, 4)), names(w.tally));
            Lane h = lane("H");
            check("H: breaking the chisel dropped the 4 waiting wool", h.tally.getOrDefault(wool, 0) == 4, names(h.tally));
            Lane k = lane("K");
            check("K: Stock Keeper order made exactly 3 barky + 2 knitted + 2 black wool (from scaled)",
                    k.tally.equals(Map.of(woolA, 3, woolB, 2, wool, 2)), names(k.tally));
            if (level().getBlockEntity(storageChest) instanceof ChestBlockEntity chest) {
                int left = 0;
                for (int s = 0; s < chest.getContainerSize(); s++)
                    if (chest.getItem(s).is(wool))
                        left += chest.getItem(s).getCount();
                int scaledLeft = 0;
                for (int s = 0; s < chest.getContainerSize(); s++)
                    if (chest.getItem(s).is(woolScaled))
                        scaledLeft += chest.getItem(s).getCount();
                check("K: exactly 5 black wool left the storage (64 -> 59)", left == 59, "left=" + left);
                check("K: the 2 scaled black wool left the storage", scaledLeft == 0, "left=" + scaledLeft);
                int zincLeft = 0;
                for (int s = 0; s < chest.getContainerSize(); s++)
                    if (chest.getItem(s).is(zinc))
                        zincLeft += chest.getItem(s).getCount();
                check("W: exactly 3 zinc left the storage (16 -> 13)", zincLeft == 13, "left=" + zincLeft);
            }
            return null;
        });
    }

    // ------------------------------------------------------------------ Stock Keeper (JEI + EMI) end to end

    private void buildStockKeeperPlan() {
        step(1, () -> {
            BlockPos base = e2e.chisel.offset(0, 0, 6);
            storageChest = base.south();
            storagePackager = base;
            stockLink = base.above();
            ticker = base.offset(-2, 0, -1);
            burner = ticker.east();
            onServer(() -> {
                ServerLevel level = level();
                level.setBlock(storageChest, Blocks.CHEST.defaultBlockState(), 3);
                if (level.getBlockEntity(storageChest) instanceof ChestBlockEntity chest)
                    chest.setItem(0, new ItemStack(wool, 64));
                if (level.getBlockEntity(storageChest) instanceof ChestBlockEntity chest)
                    chest.setItem(1, new ItemStack(woolScaled, 2));
                if (level.getBlockEntity(storageChest) instanceof ChestBlockEntity chest)
                    chest.setItem(2, new ItemStack(zinc, 16));
                // packager takes items from the side opposite its facing: facing north -> chest to the south
                level.setBlock(storagePackager, withProperty(block("create", "packager").defaultBlockState(), "facing", "north"), 3);
                level.setBlock(stockLink, withProperty(block("create", "stock_link").defaultBlockState(), "face", "floor"), 3);
                ServerPlayer player = server().getPlayerList().getPlayers().get(0);
                player.getInventory().setItem(7, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "stock_ticker"))));
                player.getInventory().setItem(8, ItemStack.EMPTY);
                player.teleportTo(level, ticker.getX() + .5, ticker.getY(), ticker.getZ() - 2.5, 0, 30);
                return null;
            });
        });
        step(10, () -> {
            mc().player.getInventory().selected = 7;
            use(stockLink); // right-click the Stock Link with the ticker: tunes it to that network
        });
        step(5, () -> use(ticker.below())); // place the tuned ticker
        step(5, () -> {
            onServer(() -> level().setBlock(burner, withProperty(block("create", "blaze_burner").defaultBlockState(), "blaze", "smouldering"), 3));
            mc().player.getInventory().selected = 8;
        });
        step(20, () -> use(burner)); // empty hand on the burner next to the ticker opens the Stock Keeper
        waitFor("Stock Keeper screen opened with the stock list loaded", () -> keeper() != null
                && keeper().getMenu().contentHolder.getLastClientsideStockSnapshotAsSummary() != null
                && keeper().getMenu().contentHolder.getLastClientsideStockSnapshotAsSummary().getCountOf(new ItemStack(wool)) > 0, 200);
        waitFor("JEI runtime is ready", () -> TestJeiPlugin.runtime != null, 400);
        step(5, () -> {
            check("JEI lists 'barky black wool -> black wool' (chiseled back to the original)",
                    backRecipe() != null && backRecipe().value().inputs().contains(woolA)
                            && backRecipe().value().inputs().contains(woolScaled) && !backRecipe().value().inputs().contains(wool), "");
            checkRechiseledTabPlus();
            check("JEI lists a Mechanical Chiseling recipe per chipped black wool variant",
                    findRecipe(woolA) != null && findRecipe(woolB) != null, "recipes=" + ChiselOrdersJEIPlugin.lastRecipes.size());
            pressJeiPlus(findRecipe(woolA));
        });
        step(5, () -> {
            CraftableBigItemStack a = craftable(woolA);
            check("JEI '+' added barky black wool to the order", a != null && a.count == 1, String.valueOf(a == null ? null : a.count));
            if (a != null)
                keeper().requestCraftable(a, 2);
            // Like a player: with the Stock Keeper open, look up knitted black wool in EMI (R) ...
            EmiRecipe emi = emiRecipe(findRecipe(woolB));
            check("EMI shows the Mechanical Chiseling recipe (through its JEI bridge)", emi != null, "");
            check("EMI has a '+' handler for it in the Stock Keeper",
                    emi != null && EmiRecipeFiller.getFirstValidHandler(emi, keeper()) != null, "");
            if (emi != null)
                EmiApi.displayRecipe(emi);
        });
        step(10, () -> shot("03a_emi_plus_button_over_stock_keeper"));
        step(1, () -> {
            // ... and click the real "+" button on the recipe page.
            int[] plus = emiPlusButton();
            check("EMI recipe page opened from the Stock Keeper shows the '+' button", plus != null,
                    String.valueOf(mc().screen));
            if (plus != null) {
                mc().screen.mouseClicked(plus[0], plus[1], 0);
                mc().screen.mouseReleased(plus[0], plus[1], 0);
            }
        });
        waitFor("back in the Stock Keeper after pressing EMI '+'", () -> keeper() != null, 100);
        step(5, () -> {
            CraftableBigItemStack b = craftable(woolB);
            check("EMI '+' added knitted black wool to the order", b != null && b.count == 1, String.valueOf(b == null ? null : b.count));
            if (b != null)
                keeper().requestCraftable(b, 1);
            // "2 black wool from any chiseled black wool": open it from the Stock Keeper and click its real "+"
            EmiRecipe back = emiRecipe(backRecipe());
            check("EMI shows one 'any chiseled black wool -> black wool' recipe", back != null, "");
            if (back != null)
                EmiApi.displayRecipe(back);
        });
        step(10, () -> shot("03b_emi_back_to_original_over_stock_keeper"));
        step(1, () -> {
            int[] plus = emiPlusButton();
            check("'any variant -> black wool' page shows an enabled '+' (scaled wool in storage)", plus != null, String.valueOf(mc().screen));
            if (plus != null) {
                mc().screen.mouseClicked(plus[0], plus[1], 0);
                mc().screen.mouseReleased(plus[0], plus[1], 0);
            }
        });
        waitFor("back in the Stock Keeper after the second EMI '+'", () -> keeper() != null, 100);
        step(5, () -> {
            CraftableBigItemStack w = craftable(wool);
            check("EMI '+' added 'black wool from any chiseled black wool' to the order", w != null && w.count == 1,
                    String.valueOf(w == null ? null : w.count));
            if (w != null)
                keeper().requestCraftable(w, 1);
            BigItemStack scaled = keeper().itemsToOrder.stream().filter(s -> s.stack.is(woolScaled)).findFirst().orElse(null);
            check("Stock Keeper will pull the 2 scaled black wool from storage", scaled != null && scaled.count == 2,
                    String.valueOf(scaled == null ? null : scaled.count));
            BigItemStack ordered = keeper().itemsToOrder.stream().filter(s -> s.stack.is(wool)).findFirst().orElse(null);
            check("Stock Keeper will pull 5 black wool (3 + 2)", ordered != null && ordered.count == 5,
                    String.valueOf(ordered == null ? null : ordered.count));
            keeper().addressBox.setValue("chisel");
        });
        step(5, () -> shot("03_stock_keeper_order"));
        step(2, () -> {
            ChiselOrderClient.lastChiselOrder = null;
            invoke(keeper(), "sendIt");
            PackageOrderWithCrafts sent = ChiselOrderClient.lastChiselOrder;
            List<JobLedger.JobSpec<ItemKey>> jobs = ChiselEncoding.decodeAll(sent);
            boolean ok = jobs.size() == 3
                    && jobs.stream().anyMatch(j -> j.target().prototype().is(woolA) && j.count() == 3)
                    && jobs.stream().anyMatch(j -> j.target().prototype().is(woolB) && j.count() == 2)
                    && jobs.stream().anyMatch(j -> j.input().prototype().is(woolScaled) && j.target().prototype().is(wool) && j.count() == 2);
            check("sent order carries all chisel jobs (barky x3, knitted x2, scaled -> black wool x2)", ok, String.valueOf(jobs.stream()
                    .map(j -> j.target() + "x" + j.count()).toList()));
        });
        buildSawStockKeeperPlan();
        step(20, () -> {
            if (mc().screen != null)
                mc().screen.onClose();
        });
        step(5, () -> {
            if (mc().screen != null)
                mc().screen.onClose();
            mc().setScreen(null);
            placeCamera();
        });
    }

    /**
     * W: the saw from the Stock Keeper. JEI "+" on the vanilla Stonecutting page (Create's own handler) for copycat
     * steps, and EMI "+" on EMI's own Stonecutting page for copycat panels, then sent to the "saw" address.
     */
    @SuppressWarnings({"unchecked", "rawtypes", "removal"})
    private void buildSawStockKeeperPlan() {
        step(5, () -> {
            check("Stock Keeper still open after the chisel order", keeper() != null, String.valueOf(mc().screen));
            if (keeper() == null)
                return;
            RecipeHolder<?> stepRecipe = sawRecipe("copycat_step_from_ingots_zinc_stonecutting");
            check("vanilla Stonecutting has zinc -> copycat step", stepRecipe != null, "");
            if (stepRecipe == null)
                return;
            IJeiRuntime rt = TestJeiPlugin.runtime;
            IRecipeCategory category = rt.getRecipeManager().getRecipeCategory(mezz.jei.api.constants.RecipeTypes.STONECUTTING);
            Optional<IRecipeTransferHandler> handler =
                    (Optional) rt.getRecipeTransferManager().getRecipeTransferHandler(keeper().getMenu(), category);
            check("JEI Stonecutting page has a Stock Keeper '+' (Create's own handler)", handler.isPresent(),
                    handler.map(h -> h.getClass().getName()).orElse("none"));
            if (handler.isEmpty())
                return;
            IRecipeLayoutDrawable layout = (IRecipeLayoutDrawable) rt.getRecipeManager()
                    .createRecipeLayoutDrawable(category, stepRecipe, rt.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
            IRecipeTransferError err = handler.get().transferRecipe(keeper().getMenu(), stepRecipe, layout.getRecipeSlotsView(), mc().player, false, false);
            check("JEI Stonecutting '+' is enabled (zinc in stock)", err == null, err == null ? "" : String.valueOf(err.getType()));
            handler.get().transferRecipe(keeper().getMenu(), stepRecipe, layout.getRecipeSlotsView(), mc().player, false, true);
            CraftableBigItemStack c = sawCraftable(step);
            check("JEI Stonecutting '+' added 4 copycat steps (1 zinc)", c != null && c.count == 4, String.valueOf(c == null ? null : c.count));
            if (c != null)
                keeper().requestCraftable(c, 4);
            RecipeHolder<?> panelRecipe = sawRecipe("copycat_panel_from_ingots_zinc_stonecutting");
            EmiRecipe emi = null;
            for (EmiRecipe r : EmiApi.getRecipeManager().getRecipes())
                if (panelRecipe != null && r.getBackingRecipe() == panelRecipe
                        && r.getCategory() == dev.emi.emi.api.recipe.VanillaEmiRecipeCategories.STONECUTTING)
                    emi = r;
            // Create's "Block Cutting" page (all cuts of zinc as one recipe) must explain its "+" instead
            IRecipeCategory cutting = rt.getRecipeManager().getRecipeCategory(ChiselOrdersJEIPlugin.BlockCuttingTransfer.TYPE);
            Optional<IRecipeTransferHandler> cuttingHandler =
                    (Optional) rt.getRecipeTransferManager().getRecipeTransferHandler(keeper().getMenu(), cutting);
            check("Create's Block Cutting page uses this addon's '+' message handler",
                    cuttingHandler.isPresent() && cuttingHandler.get() instanceof ChiselOrdersJEIPlugin.BlockCuttingTransfer,
                    cuttingHandler.map(h -> h.getClass().getName()).orElse("none"));
            check("EMI shows zinc -> copycat panel on its own Stonecutting page", emi != null, "");
            check("EMI Stonecutting page has a '+' in the Stock Keeper",
                    emi != null && EmiRecipeFiller.getFirstValidHandler(emi, keeper()) != null, "");
            if (emi != null)
                EmiApi.displayRecipe(emi);
        });
        step(10, () -> shot("03c_emi_stonecutting_over_stock_keeper"));
        step(1, () -> {
            int[] plus = emiPlusButton();
            check("EMI Stonecutting page opened from the Stock Keeper shows the '+' button", plus != null, String.valueOf(mc().screen));
            if (plus != null) {
                mc().screen.mouseClicked(plus[0], plus[1], 0);
                mc().screen.mouseReleased(plus[0], plus[1], 0);
            }
        });
        waitFor("back in the Stock Keeper after the EMI Stonecutting '+'", () -> keeper() != null, 100);
        step(5, () -> {
            CraftableBigItemStack p = sawCraftable(panel);
            check("EMI Stonecutting '+' added 4 copycat panels", p != null && p.count == 4, String.valueOf(p == null ? null : p.count));
            BigItemStack z = keeper().itemsToOrder.stream().filter(s -> s.stack.is(zinc)).findFirst().orElse(null);
            check("Stock Keeper will pull 3 zinc (2 for steps + 1 for panels)", z != null && z.count == 3,
                    String.valueOf(z == null ? null : z.count));
            keeper().addressBox.setValue("saw");
        });
        step(5, () -> shot("03d_stock_keeper_saw_order"));
        step(2, () -> {
            ChiselOrderClient.lastChiselOrder = null;
            invoke(keeper(), "sendIt");
            PackageOrderWithCrafts sent = ChiselOrderClient.lastChiselOrder;
            List<JobLedger.JobSpec<ItemKey>> jobs = ChiselEncoding.decodeAll(sent);
            boolean ok = jobs.size() == 2
                    && jobs.stream().anyMatch(j -> j.input().prototype().is(zinc) && j.target().prototype().is(step) && j.count() == 2)
                    && jobs.stream().anyMatch(j -> j.input().prototype().is(zinc) && j.target().prototype().is(panel) && j.count() == 1);
            check("sent saw order carries the saw jobs (zinc -> steps x2, zinc -> panels x1)", ok, String.valueOf(jobs.stream()
                    .map(j -> j.input() + "->" + j.target() + "x" + j.count()).toList()));
        });
    }

    private static RecipeHolder<?> sawRecipe(String path) {
        return mc().level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("create", path)).orElse(null);
    }

    private CraftableBigItemStack sawCraftable(Item target) {
        StockKeeperRequestScreen screen = keeper();
        if (screen == null)
            return null;
        for (CraftableBigItemStack c : screen.recipesToOrder)
            if (!(c.recipe instanceof ChiselOrderRecipe) && c.stack.is(target))
                return c;
        return null;
    }

    /** "+" on Rechiseled's own group page must explain itself instead of silently doing nothing. */
    @SuppressWarnings({"unchecked", "rawtypes", "removal"})
    private void checkRechiseledTabPlus() {
        IJeiRuntime rt = TestJeiPlugin.runtime;
        StockKeeperRequestScreen screen = keeper();
        IRecipeCategory category = rt.getRecipeManager().getRecipeCategory(
                com.supermartijn642.rechiseled.compat.jei.ChiselingJEIPlugin.CHISELING_RECIPE_TYPE);
        Optional<IRecipeTransferHandler> handler =
                (Optional) rt.getRecipeTransferManager().getRecipeTransferHandler(screen.getMenu(), category);
        check("Rechiseled's Chiseling tab uses this addon's '+' handler in the Stock Keeper",
                handler.isPresent() && handler.get() instanceof ChiselOrdersJEIPlugin.RechiseledGroupTransfer,
                handler.map(h -> h.getClass().getName()).orElse("none"));
        if (handler.isEmpty())
            return;
        Object group = ChiselingRecipeManager.get(true).getRecipeForItem(woolA);
        IRecipeLayoutDrawable layout = (IRecipeLayoutDrawable) rt.getRecipeManager()
                .createRecipeLayoutDrawable(category, group, rt.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
        int before = screen.recipesToOrder.size();
        IRecipeTransferError err = handler.get().transferRecipe(screen.getMenu(), group, layout.getRecipeSlotsView(), mc().player, false, true);
        check("Rechiseled tab '+' shows a message (points to Mechanical Chiseling) and adds nothing",
                err != null && err.getType() == IRecipeTransferError.Type.USER_FACING && screen.recipesToOrder.size() == before,
                err == null ? "no error" : String.valueOf(err.getType()));
    }

    @SuppressWarnings({"unchecked", "rawtypes", "removal"})
    private void pressJeiPlus(RecipeHolder<ChiselOrderRecipe> recipe) {
        IJeiRuntime rt = TestJeiPlugin.runtime;
        StockKeeperRequestScreen screen = keeper();
        IRecipeCategory<RecipeHolder<ChiselOrderRecipe>> category = rt.getRecipeManager().getRecipeCategory(ChiselOrdersJEIPlugin.TYPE);
        Optional<IRecipeTransferHandler<?, RecipeHolder<ChiselOrderRecipe>>> handler =
                (Optional) rt.getRecipeTransferManager().getRecipeTransferHandler(screen.getMenu(), category);
        check("JEI picks this addon's Stock Keeper '+' handler for Mechanical Chiseling",
                handler.isPresent() && handler.get() instanceof ChiselOrdersJEIPlugin.StockKeeperChiselTransfer,
                handler.map(h -> h.getClass().getName()).orElse("none"));
        if (handler.isEmpty())
            return;
        IRecipeLayoutDrawable<RecipeHolder<ChiselOrderRecipe>> layout = rt.getRecipeManager()
                .createRecipeLayoutDrawable(category, recipe, rt.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
        IRecipeTransferHandler raw = handler.get();
        IRecipeTransferError check = raw.transferRecipe(screen.getMenu(), recipe, layout.getRecipeSlotsView(), mc().player, false, false);
        check("JEI '+' is enabled for the recipe (wool in stock)", check == null, check == null ? "" : String.valueOf(check.getType()));
        raw.transferRecipe(screen.getMenu(), recipe, layout.getRecipeSlotsView(), mc().player, false, true);
    }

    private void pressEmiPlus(RecipeHolder<ChiselOrderRecipe> recipe) {
        EmiRecipe emi = null;
        for (EmiRecipe r : EmiApi.getRecipeManager().getRecipes()) {
            if (r instanceof JemiRecipe<?> jr && jr.recipe == recipe) {
                emi = r;
                break;
            }
        }
        check("EMI shows the Mechanical Chiseling recipe (through its JEI bridge)", emi != null, "");
        if (emi == null)
            return;
        StockKeeperRequestScreen screen = keeper();
        check("EMI has a '+' handler for it in the Stock Keeper", EmiRecipeFiller.getFirstValidHandler(emi, screen) != null, "");
        boolean filled = EmiRecipeFiller.performFill(emi, screen, EmiCraftContext.Type.FILL_BUTTON, EmiCraftContext.Destination.NONE, 1);
        check("EMI '+' runs", filled, "");
    }

    private static EmiRecipe emiRecipe(RecipeHolder<ChiselOrderRecipe> recipe) {
        for (EmiRecipe r : EmiApi.getRecipeManager().getRecipes())
            if (r instanceof JemiRecipe<?> jr && jr.recipe == recipe)
                return r;
        return null;
    }

    /** Screen position of the "+" (fill) button on the open EMI recipe page, or null. */
    @SuppressWarnings("unchecked")
    private static int[] emiPlusButton() {
        if (!(mc().screen instanceof dev.emi.emi.screen.RecipeScreen rs))
            return null;
        try {
            java.lang.reflect.Field f = dev.emi.emi.screen.RecipeScreen.class.getDeclaredField("currentPage");
            f.setAccessible(true);
            for (dev.emi.emi.screen.WidgetGroup group : (List<dev.emi.emi.screen.WidgetGroup>) f.get(rs))
                for (dev.emi.emi.api.widget.Widget w : group.widgets)
                    if (w instanceof dev.emi.emi.api.widget.RecipeFillButtonWidget) {
                        dev.emi.emi.api.widget.Bounds b = w.getBounds();
                        return new int[]{group.x + b.x() + b.width() / 2, group.y + b.y() + b.height() / 2};
                    }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return null;
    }

    /** The single "any chiseled black wool -> black wool" recipe. */
    private RecipeHolder<ChiselOrderRecipe> backRecipe() {
        for (RecipeHolder<ChiselOrderRecipe> r : ChiselOrdersJEIPlugin.lastRecipes)
            if (r.value().target() == wool && r.value().inputs().size() > 1)
                return r;
        return null;
    }

    private RecipeHolder<ChiselOrderRecipe> findRecipe(Item target) {
        for (RecipeHolder<ChiselOrderRecipe> r : ChiselOrdersJEIPlugin.lastRecipes)
            if (r.value().target() == target && r.value().input() == wool)
                return r;
        return null;
    }

    private CraftableBigItemStack craftable(Item target) {
        StockKeeperRequestScreen screen = keeper();
        if (screen == null)
            return null;
        for (CraftableBigItemStack c : screen.recipesToOrder)
            if (c.recipe instanceof ChiselOrderRecipe r && r.target() == target)
                return c;
        return null;
    }

    private static StockKeeperRequestScreen keeper() {
        return mc().screen instanceof StockKeeperRequestScreen s ? s : null;
    }

    private void use(BlockPos pos) {
        mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
        mc().gameMode.useItemOn(mc().player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    // ------------------------------------------------------------------ helpers

    private Lane lane(String name) {
        for (Lane lane : lanes)
            if (lane.name.equals(name))
                return lane;
        throw new IllegalStateException("no lane " + name);
    }

    private static JobLedger<ItemKey> ledger(Lane lane) {
        BlockEntity be = level().getBlockEntity(lane.chisel);
        return be instanceof ChiselOrderHolder h ? h.rechiseledorders$orders().ledger() : new JobLedger<>();
    }

    private static String ledgerInfo(Lane lane) {
        JobLedger<ItemKey> l = ledger(lane);
        return "jobs=" + l.jobs().size() + " buffered=" + l.bufferedCount();
    }

    private static void schedule(Lane lane, long at, Runnable action) {
        lane.scheduledAt.add(new long[]{at, 0});
        lane.scheduled.add(action);
    }

    private static ItemStack orderBox(int orderId, PackageOrderWithCrafts context, Item item, int count) {
        ItemStack box = PackageItem.containing(List.of(new ItemStack(item, count)));
        PackageItem.setOrder(box, orderId, 0, true, 0, true, context);
        return box;
    }

    /** Order context: {@code ordered} of {@code input}, then (target, count) pairs as chisel jobs. */
    private static PackageOrderWithCrafts context(Item input, int ordered, Object... jobs) {
        List<CraftingEntry> crafts = new ArrayList<>();
        for (int i = 0; i < jobs.length; i += 2)
            crafts.add(ChiselEncoding.encode(new ItemStack(input), new ItemStack((Item) jobs[i]), (Integer) jobs[i + 1]));
        return new PackageOrderWithCrafts(new PackageOrder(List.of(new BigItemStack(new ItemStack(input), ordered))), crafts);
    }

    private static Item item(String ns, String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    private static Block block(String ns, String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState withProperty(BlockState state, String name, String value) {
        Property property = state.getBlock().getStateDefinition().getProperty(name);
        if (property == null)
            throw new IllegalArgumentException(state + " has no property " + name);
        return state.setValue(property, (Comparable) property.getValue(value).orElseThrow());
    }

    private static String names(Map<Item, Integer> map) {
        StringBuilder sb = new StringBuilder("{");
        map.forEach((k, v) -> sb.append(BuiltInRegistries.ITEM.getKey(k).getPath()).append('=').append(v).append(' '));
        return sb.append('}').toString();
    }

    private static Object invoke(Object target, String method) {
        try {
            Method m = target.getClass().getDeclaredMethod(method);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void shot(String name) {
        Screenshot.grab(mc().gameDirectory, "rechiseledorders_" + name + ".png", mc().getMainRenderTarget(), c -> {
        });
        report.add("SHOT screenshots/rechiseledorders_" + name + ".png");
    }

    private void check(String what, boolean ok, String detail) {
        if (ok)
            pass++;
        else
            fail++;
        String line = (ok ? "PASS " : "FAIL ") + what + (ok || detail.isEmpty() ? "" : "  [" + detail + "]");
        report.add(line);
        LOG.info("[CHISEL TEST] {}", line);
        if (mc().player != null)
            mc().player.displayClientMessage(Component.literal((ok ? "§a" : "§c") + line), false);
    }

    private void finish() {
        finished = true;
        String summary = "RESULT " + (fail == 0 ? "ALL PASSED" : "FAILURES") + ": " + pass + " passed, " + fail + " failed";
        report.add(0, summary);
        LOG.info("[CHISEL TEST] {}", summary);
        if (mc().player != null)
            mc().player.displayClientMessage(Component.literal((fail == 0 ? "§a" : "§c") + summary), false);
        try {
            Path out = mc().gameDirectory.toPath().resolve("rechiseledorders-test-report.txt");
            Files.write(out, report, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("[CHISEL TEST] could not write report", e);
        }
        if (!Boolean.getBoolean("rechiseledorders.keepOpen"))
            stopIn = 100;
    }
}
