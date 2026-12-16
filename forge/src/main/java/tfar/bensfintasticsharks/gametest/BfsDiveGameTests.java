package tfar.bensfintasticsharks.gametest;

import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import tfar.bensfintasticsharks.debug.BfsDebugManager;
import tfar.bensfintasticsharks.dive.DiveOxygenManager;
import tfar.bensfintasticsharks.dive.DiveSuitEligibility;
import tfar.bensfintasticsharks.dive.DiveTravelController;
import tfar.bensfintasticsharks.init.ModItems;
import tfar.bensfintasticsharks.mixin.LivingEntityJumpingAccessor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@GameTestHolder("bfsdive")
public final class BfsDiveGameTests {

    private BfsDiveGameTests() {
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void fullSuitEligibilityAndLandlikeTravel(GameTestHelper helper) {
        prepareWater(helper);
        Player player = makePlayer(helper, new BlockPos(3, 3, 3));
        equipFullSuit(player);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(tfar.bensfintasticsharks.item.DiveArmorMaterial.DIVE.getEquipSound()
                            == net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON,
                    "dive armor must use the iron metallic equip sound");
            player.tick();
            DiveSuitEligibility.Result result = DiveSuitEligibility.evaluate(player);
            helper.assertTrue(result.eligible(),
                    "a full suit in water must activate dive eligibility");

            player.setPos(helper.absolutePos(new BlockPos(3, 8, 3)).getCenter());
            player.setOnGround(false);
            player.setDeltaMovement(Vec3.ZERO);
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(false);
            helper.assertTrue(DiveTravelController.apply(player, Vec3.ZERO),
                    "eligible player travel must be owned by the dive controller");
            helper.assertTrue(player.getDeltaMovement().y < -0.02D
                            && player.getDeltaMovement().y > -0.04D,
                    "dive travel must apply gradual weighted underwater gravity when no jump is pressed, y="
                            + player.getDeltaMovement().y + ", pos=" + player.position()
                            + ", onGround=" + player.onGround() + ", inWater=" + player.isInWater()
                            + ", block=" + player.level().getBlockState(player.blockPosition()));

            for (int tick = 0; tick < 30; tick++) {
                player.setPos(helper.absolutePos(new BlockPos(3, 8, 3)).getCenter());
                player.setOnGround(false);
                DiveTravelController.apply(player, Vec3.ZERO);
            }
            helper.assertTrue(player.getDeltaMovement().y >= DiveTravelController.MAX_DOWNWARD_SPEED - 1.0E-6D
                            && player.getDeltaMovement().y < -0.15D,
                    "weighted underwater descent must cap smoothly instead of dropping like air, y="
                            + player.getDeltaMovement().y);

            player.setOnGround(false);
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(true);
            player.setDeltaMovement(Vec3.ZERO);
            DiveTravelController.apply(player, Vec3.ZERO);
            helper.assertTrue(player.getDeltaMovement().y <= 0.0D,
                    "jumping while unsupported underwater must not swim the player upward, y="
                            + player.getDeltaMovement().y + ", pos=" + player.position()
                            + ", onGround=" + player.onGround() + ", jumping="
                            + ((LivingEntityJumpingAccessor) player).bfs$isJumping());
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(false);
            DiveTravelController.apply(player, Vec3.ZERO);

            player.setOnGround(true);
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(true);
            player.setDeltaMovement(Vec3.ZERO);
            DiveTravelController.apply(player, Vec3.ZERO);
            helper.assertTrue(player.getDeltaMovement().y > 0.20D,
                    "a jump from solid footing must retain the normal land-like impulse, y="
                            + player.getDeltaMovement().y);
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 60)
    public static void fullSuitUnderwaterSwimDashIsBriefAndHasCooldown(GameTestHelper helper) {
        prepareWater(helper);
        Player player = makePlayer(helper, new BlockPos(3, 5, 3));
        equipFullSuit(player);
        helper.runAfterDelay(5, () -> {
            player.setPos(helper.absolutePos(new BlockPos(3, 6, 3)).getCenter());
            player.setYRot(0.0F);
            player.setXRot(0.0F);
            player.setOnGround(false);
            player.setDeltaMovement(Vec3.ZERO);
            player.setSprinting(true);
            player.tick();

            Vec3 forward = new Vec3(0.0D, 0.0D, 1.0D);
            helper.assertTrue(DiveTravelController.apply(player, forward),
                    "swim dash must be owned by DiveTravelController");
            helper.assertTrue(player.isSwimming(),
                    "sprinting forward underwater in full suit must activate brief swim animation");
            helper.assertTrue(DiveTravelController.isSwimDashing(player)
                            && player.getForcedPose() == net.minecraft.world.entity.Pose.SWIMMING,
                    "active swim dash must hold Pose.SWIMMING against standing forced pose");
            helper.assertTrue(player.getDeltaMovement().horizontalDistance() > 0.15D,
                    "swim dash must provide forward underwater burst speed");

            for (int tick = 1; tick < DiveTravelController.DASH_DURATION_TICKS; tick++) {
                player.setPos(helper.absolutePos(new BlockPos(3, 6, 3)).getCenter());
                DiveTravelController.apply(player, forward);
            }
            helper.assertTrue(!player.isSwimming() && !DiveTravelController.isSwimDashing(player),
                    "swim dash must end and exit swimming animation after DASH_DURATION_TICKS");
            helper.assertTrue(player.getForcedPose() == net.minecraft.world.entity.Pose.STANDING,
                    "ending swim dash must restore upright dive standing pose");

            player.setSprinting(true);
            DiveTravelController.apply(player, forward);
            helper.assertTrue(!player.isSwimming(),
                    "swim dash must respect cooldown and prevent continuous swimming");

            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void equippingSuitClearsWaterLiftAndSpaceCannotSwimUpward(GameTestHelper helper) {
        prepareWater(helper);
        Player player = makePlayer(helper, new BlockPos(3, 3, 3));
        helper.runAfterDelay(5, () -> {
            player.setPos(helper.absolutePos(new BlockPos(3, 8, 3)).getCenter());
            player.setOnGround(false);
            player.setDeltaMovement(0.0D, 0.8D, 0.0D);
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(true);
            equipFullSuit(player);
            DiveTravelController.apply(player, Vec3.ZERO);
            helper.assertTrue(player.getDeltaMovement().y <= 0.0D,
                    "entering dive mode while holding jump must cancel inherited water lift without launching");
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(false);
            player.setOnGround(false);
            DiveTravelController.apply(player, Vec3.ZERO);
            ((LivingEntityJumpingAccessor) player).bfs$setJumping(true);
            player.setOnGround(false);
            DiveTravelController.apply(player, Vec3.ZERO);
            helper.assertTrue(player.getDeltaMovement().y <= 0.0D,
                    "a fresh jump press in open water must not propel the player upward, y="
                            + player.getDeltaMovement().y + ", pos=" + player.position()
                            + ", onGround=" + player.onGround() + ", jumping="
                            + ((LivingEntityJumpingAccessor) player).bfs$isJumping()
                            + ", state=" + player.getPersistentData());
            double firstJumpVelocity = player.getDeltaMovement().y;
            player.setOnGround(false);
            DiveTravelController.apply(player, Vec3.ZERO);
            helper.assertTrue(player.getDeltaMovement().y < firstJumpVelocity,
                    "holding jump must not add another impulse on the next tick");
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void oxygenDrainOverrideUsesRateAndClampsBounds(GameTestHelper helper) {
        prepareWater(helper);
        MutableTestPlayer player = makeMutablePlayer(helper, new BlockPos(3, 3, 3));
        equipFullSuit(player);
        helper.runAfterDelay(5, () -> {
            try {
                DiveOxygenManager.readReserve(player);
                setReserve(player, 100);
                helper.assertTrue(DiveOxygenManager.setDrainTicksPerSecond(-1) == 0,
                        "the drain override must clamp below zero to a paused drain");
                for (int tick = 0; tick < 20; tick++) {
                    player.tickCount = tick + 1;
                    DiveOxygenManager.tick(player);
                }
                helper.assertTrue(DiveOxygenManager.readReserve(player) == 100,
                        "zero drain must preserve the oxygen reserve");

                DiveOxygenManager.setDrainTicksPerSecond(10);
                for (int tick = 0; tick < 40; tick++) {
                    player.tickCount = tick + 21;
                    DiveOxygenManager.tick(player);
                }
                helper.assertTrue(DiveOxygenManager.readReserve(player) == 80,
                        "ten reserve ticks per second must consume twenty over forty game ticks");
                helper.assertTrue(DiveOxygenManager.setDrainTicksPerSecond(
                                DiveOxygenManager.MAX_DRAIN_TICKS_PER_SECOND + 1)
                                == DiveOxygenManager.MAX_DRAIN_TICKS_PER_SECOND,
                        "the drain override must clamp to its documented maximum");
            } finally {
                DiveOxygenManager.resetDebugSettings();
                player.remove(Entity.RemovalReason.DISCARDED);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void oxygenReserveUsesOnlySubmergedTicksAndRealAirRefill(GameTestHelper helper) {
        prepareWater(helper);
        Player player = makePlayer(helper, new BlockPos(3, 3, 3));
        equipFullSuit(player);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(tfar.bensfintasticsharks.item.DiveArmorMaterial.DIVE.getEquipSound()
                            == net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON,
                    "dive armor must use the iron metallic equip sound");
            player.tick();
            for (int tick = 0; tick < DiveOxygenManager.MAX_RESERVE_TICKS; tick++) {
                player.tickCount = tick + 1;
                DiveOxygenManager.tick(player);
            }
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 0,
                    "the protected reserve must end after exactly 6000 submerged ticks");
            helper.assertTrue(player.getAirSupply() == 0,
                    "normal drowning air must begin when the custom reserve is empty");

            player.setPos(3.5D, 100.0D, 3.5D);
            player.tick();
            for (int tick = 0; tick < 300; tick++) {
                player.tickCount = DiveOxygenManager.MAX_RESERVE_TICKS + tick + 1;
                DiveOxygenManager.tick(player);
            }
            helper.assertTrue(DiveOxygenManager.readReserve(player) == DiveOxygenManager.MAX_RESERVE_TICKS,
                    "real air must refill the reserve by 20 ticks for 300 ticks");

            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            int retained = DiveOxygenManager.readReserve(player);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == retained,
                    "removing one piece must not refill or reset the reserve");
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void bubbleColumnRefillsDiveOxygenUnderwater(GameTestHelper helper) {
        prepareWater(helper);
        helper.setBlock(new BlockPos(3, 0, 3), Blocks.SOUL_SAND.defaultBlockState());
        for (int y = 1; y <= 6; y++) {
            helper.setBlock(new BlockPos(3, y, 3), Blocks.BUBBLE_COLUMN.defaultBlockState());
        }
        Player player = makePlayer(helper, new BlockPos(3, 2, 3));
        equipFullSuit(player);
        setReserve(player, 2000);
        helper.runAfterDelay(5, () -> {
            player.setPos(helper.absolutePos(new BlockPos(3, 2, 3)).getCenter());
            player.tick();
            setReserve(player, 2000);
            helper.assertTrue(DiveSuitEligibility.isInBubbleColumn(player),
                    "player inside soul sand bubble column must be detected as inBubbleColumn");
            for (int tick = 0; tick < 20; tick++) {
                DiveOxygenManager.tick(player);
            }
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 2000 + 20 * DiveOxygenManager.BUBBLE_COLUMN_REFILL_TICKS,
                    "bubble column must refill dive oxygen underwater by 10 ticks/tick, got "
                            + DiveOxygenManager.readReserve(player));
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void oxygenSchemaRepairsCorruptionAndPreservesNewerState(GameTestHelper helper) {
        prepareWater(helper);
        Player missing = makePlayer(helper, new BlockPos(2, 3, 2));
        Player corrupt = makePlayer(helper, new BlockPos(4, 3, 2));
        Player newer = makePlayer(helper, new BlockPos(6, 3, 2));
        equipFullSuit(missing);
        equipFullSuit(corrupt);
        equipFullSuit(newer);
        corrupt.getPersistentData().putInt("bfs_dive_oxygen_schema", DiveOxygenManager.SCHEMA);
        corrupt.getPersistentData().putBoolean("bfs_dive_oxygen_initialized", true);
        corrupt.getPersistentData().putInt("bfs_dive_oxygen_ticks", -7);
        newer.getPersistentData().putInt("bfs_dive_oxygen_schema", DiveOxygenManager.SCHEMA + 1);
        newer.getPersistentData().putBoolean("bfs_dive_oxygen_initialized", true);
        newer.getPersistentData().putInt("bfs_dive_oxygen_ticks", 1234);
        helper.runAfterDelay(10, () -> {
            missing.setPos(helper.absolutePos(new BlockPos(2, 2, 2)).getCenter());
            corrupt.setPos(helper.absolutePos(new BlockPos(4, 2, 2)).getCenter());
            newer.setPos(helper.absolutePos(new BlockPos(6, 2, 2)).getCenter());
            missing.setDeltaMovement(Vec3.ZERO);
            corrupt.setDeltaMovement(Vec3.ZERO);
            newer.setDeltaMovement(Vec3.ZERO);
            DiveOxygenManager.tick(missing);
            helper.assertTrue(missing.getPersistentData().getBoolean("bfs_dive_oxygen_initialized")
                            && missing.getPersistentData().getInt("bfs_dive_oxygen_ticks") >= 0
                            && missing.getPersistentData().getInt("bfs_dive_oxygen_ticks")
                            <= DiveOxygenManager.MAX_RESERVE_TICKS,
                    "missing state must initialize once within the supported reserve range");
            DiveOxygenManager.tick(corrupt);
            helper.assertTrue(DiveOxygenManager.readReserve(corrupt) == 0,
                    "established supported corruption must repair to zero, value="
                            + DiveOxygenManager.readReserve(corrupt));
            DiveOxygenManager.tick(newer);
            helper.assertTrue(newer.getPersistentData().getInt("bfs_dive_oxygen_schema")
                            == DiveOxygenManager.SCHEMA + 1
                            && newer.getPersistentData().getInt("bfs_dive_oxygen_ticks") == 1234,
                    "newer schema state must remain opaque and unchanged");
            helper.assertTrue(!DiveOxygenManager.supportsSchema(newer),
                    "newer schema must be rejected without downgrade");
            missing.remove(Entity.RemovalReason.DISCARDED);
            corrupt.remove(Entity.RemovalReason.DISCARDED);
            newer.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 20)
    public static void oxygenReserveSurvivesDrainSettingAddition(GameTestHelper helper) {
        Player legacy = makePlayer(helper, new BlockPos(3, 3, 3));
        legacy.getPersistentData().putInt("bfs_dive_oxygen_schema", 1);
        legacy.getPersistentData().putBoolean("bfs_dive_oxygen_initialized", true);
        legacy.getPersistentData().putInt("bfs_dive_oxygen_ticks", 4321);

        helper.assertTrue(DiveOxygenManager.readReserve(legacy) == 4321,
                "the new session drain setting must preserve existing schema-1 oxygen");
        helper.assertTrue(DiveOxygenManager.schema(legacy) == 1,
                "adding a drain remainder must not bump the established reserve schema");
        legacy.remove(Entity.RemovalReason.DISCARDED);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 40)
    public static void waterWorkKeepsMatchingBreakSpeed(GameTestHelper helper) {
        prepareWater(helper);
        Player player = makePlayer(helper, new BlockPos(3, 2, 3));
        equipFullSuit(player);
        BlockPos target = helper.absolutePos(new BlockPos(3, 2, 3));
        helper.runAfterDelay(10, () -> {
            player.setOnGround(true);
            float submerged = player.getDigSpeed(Blocks.STONE.defaultBlockState(), target);
            player.setPos(helper.absolutePos(new BlockPos(3, 20, 3)).getCenter());
            float dry = player.getDigSpeed(Blocks.STONE.defaultBlockState(), target);
            helper.assertTrue(Math.abs(submerged - dry) <= 0.0001F,
                    "a full dive suit must preserve the same break speed in water and air");
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive_matrix", timeoutTicks = 100)
    public static void oxygenEffectsAndEligibilityModes(GameTestHelper helper) {
        prepareWater(helper);
        MutableTestPlayer player = makeMutablePlayer(helper, new BlockPos(3, 3, 3));
        equipFullSuit(player);
        helper.runAfterDelay(5, () -> {
            DiveOxygenManager.readReserve(player);
            setReserve(player, 120);
            player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200));
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 120,
                    "water breathing must pause reserve consumption");

            player.removeEffect(MobEffects.WATER_BREATHING);
            player.getItemBySlot(EquipmentSlot.HEAD).enchant(Enchantments.RESPIRATION, 3);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 119,
                    "respiration must not extend the custom reserve");

            // Move clear of the explicitly prepared water pool. A high-altitude
            // teleport can leave the test player's cached eye-fluid state stale.
            player.setPos(player.getX() + 8.0D, player.getY(), player.getZ());
            player.tick();
            helper.assertTrue(!DiveSuitEligibility.evaluate(player).submergedEyes(),
                    "the refill check must run with the player's eyes in real air");
            setReserve(player, 120);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 140,
                    "real air must refill the reserve by twenty ticks, reserve="
                            + DiveOxygenManager.readReserve(player)
                            + ", submerged=" + DiveSuitEligibility.evaluate(player).submergedEyes());

            player.setPos(helper.absolutePos(new BlockPos(3, 3, 3)).getCenter());
            player.tick();
            player.creative = true;
            setReserve(player, 120);
            DiveOxygenManager.tick(player);
            helper.assertTrue(!DiveSuitEligibility.evaluate(player).eligible()
                            && DiveOxygenManager.readReserve(player) == 120,
                    "creative mode must leave dive movement and oxygen inactive");

            player.creative = false;
            player.spectator = true;
            DiveOxygenManager.tick(player);
            helper.assertTrue(!DiveSuitEligibility.evaluate(player).eligible()
                            && DiveOxygenManager.readReserve(player) == 120,
                    "spectator mode must leave dive movement and oxygen inactive");

            player.spectator = false;
            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            DiveOxygenManager.tick(player);
            helper.assertTrue(!DiveSuitEligibility.evaluate(player).fullSuit()
                            && DiveOxygenManager.readReserve(player) == 120,
                    "partial equipment must preserve the reserve without activating it");

            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.DIVE_CHESTPLATE));
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.DIVE_HELMET));
            helper.setBlock(new BlockPos(3, 5, 3), Blocks.BUBBLE_COLUMN.defaultBlockState());
            player.tick();
            setReserve(player, 120);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveSuitEligibility.evaluate(player).submergedEyes()
                            && DiveOxygenManager.readReserve(player) == 119,
                    "a bubble column must remain a submerged oxygen state");
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive_matrix", timeoutTicks = 60)
    public static void oxygenClonePreservesReserveAndRevision(GameTestHelper helper) {
        prepareWater(helper);
        MutableTestPlayer original = makeMutablePlayer(helper, new BlockPos(2, 3, 2));
        MutableTestPlayer replacement = makeMutablePlayer(helper, new BlockPos(6, 3, 2));
        equipFullSuit(original);
        helper.runAfterDelay(5, () -> {
            DiveOxygenManager.readReserve(original);
            setReserve(original, 321);
            DiveOxygenManager.tick(original);
            long sourceRevision = DiveOxygenManager.revision(original);
            int sourceReserve = DiveOxygenManager.readReserve(original);
            DiveOxygenManager.copy(original, replacement);
            helper.assertTrue(DiveOxygenManager.readReserve(replacement) == sourceReserve,
                    "a cloned player must retain the supported oxygen reserve");
            helper.assertTrue(DiveOxygenManager.schema(replacement) == DiveOxygenManager.SCHEMA,
                    "a cloned player must retain the oxygen schema");
            helper.assertTrue(DiveOxygenManager.revision(replacement) == sourceRevision,
                    "a cloned player must retain the authoritative revision");
            original.remove(Entity.RemovalReason.DISCARDED);
            replacement.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive_lifecycle", timeoutTicks = 7600)
    public static void continuousReserveIntervalUsesRealAirRefill(GameTestHelper helper) {
        helper.getLevel().getGameRules()
                .getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING)
                .set(false, helper.getLevel().getServer());
        helper.getLevel().setDayTime(1000L);
        prepareWater(helper);
        helper.runAfterDelay(10, () -> {
            ServerPlayer player = makeServerPlayer(helper, new BlockPos(3, 3, 3));
            equipFullSuit(player);
            player.setNoGravity(true);
            player.setOnGround(true);
            player.doTick();
            DiveSuitEligibility.Result initialEligibility = DiveSuitEligibility.evaluate(player);
            helper.assertTrue(initialEligibility.fullSuit() && initialEligibility.submergedEyes(),
                    "server player must start fully suited with submerged eyes");
            BfsDebugManager.stop("dive_lifecycle_setup");
            CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack()
                    .withLevel(helper.getLevel())
                    .withPosition(player.position())
                    .withPermission(4);
            BfsDebugManager.StartResult started = BfsDebugManager.start(source, "dive", 7200, java.util.List.of(player));
            helper.assertTrue(started.started(), "the continuous dive capture must start for one explicit player");
            LifecycleWitness witness = new LifecycleWitness(helper, player,
                    started.activeSession().outputPath(), helper.getLevel().getGameTime());
            helper.runAfterDelay(20, witness::step);
        });
    }

    private static void prepareWater(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE.defaultBlockState());
                for (int y = 1; y < 11; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.WATER.defaultBlockState());
                }
            }
        }
    }

    private static Player makePlayer(GameTestHelper helper, BlockPos localPosition) {
        Player player = new Player(helper.getLevel(), BlockPos.ZERO, 0.0F,
                new GameProfile(UUID.randomUUID(), "dive-fixture")) {
            @Override
            public boolean isCreative() {
                return false;
            }

            @Override
            public boolean isSpectator() {
                return false;
            }
        };
        player.setPos(helper.absolutePos(localPosition).getCenter());
        helper.getLevel().addFreshEntity(player);
        return player;
    }

    private static ServerPlayer makeServerPlayer(GameTestHelper helper, BlockPos localPosition) {
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "dive-lifecycle"));
        player.setPos(helper.absolutePos(localPosition).getCenter());
        player.connection = new ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND), player);
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static void equipFullSuit(Player player) {
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.DIVE_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.DIVE_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(ModItems.DIVE_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(ModItems.DIVE_BOOTS));
    }

    private static void setReserve(Player player, int reserve) {
        player.getPersistentData().putInt("bfs_dive_oxygen_schema", DiveOxygenManager.SCHEMA);
        player.getPersistentData().putBoolean("bfs_dive_oxygen_initialized", true);
        player.getPersistentData().putInt("bfs_dive_oxygen_ticks", reserve);
    }

    private static MutableTestPlayer makeMutablePlayer(GameTestHelper helper, BlockPos localPosition) {
        MutableTestPlayer player = new MutableTestPlayer(helper);
        player.setPos(helper.absolutePos(localPosition).getCenter());
        helper.getLevel().addFreshEntity(player);
        return player;
    }

    private static final class MutableTestPlayer extends Player {
        private boolean creative;
        private boolean spectator;

        private MutableTestPlayer(GameTestHelper helper) {
            super(helper.getLevel(), BlockPos.ZERO, 0.0F,
                    new GameProfile(UUID.randomUUID(), "dive-matrix"));
        }

        @Override
        public boolean isCreative() {
            return creative;
        }

        @Override
        public boolean isSpectator() {
            return spectator;
        }
    }

    private static final class LifecycleWitness {
        private enum Stage {
            SUBMERGED,
            LEAVING,
            REFILLING,
            HOLDING_AIR,
            COMPLETE
        }

        private final GameTestHelper helper;
        private final ServerPlayer player;
        private final Path output;
        private final long captureStart;
        private Stage stage = Stage.SUBMERGED;
        private int protectedTicks;
        private int emptyTicks;
        private int refillTicks;
        private int previousReserve = -1;
        private boolean sawFirstEmpty;

        private LifecycleWitness(GameTestHelper helper, ServerPlayer player, Path output, long captureStart) {
            this.helper = helper;
            this.player = player;
            this.output = output;
            this.captureStart = captureStart;
        }

        private void step() {
            try {
                if (stage == Stage.SUBMERGED) {
                    player.setDeltaMovement(Vec3.ZERO);
                    player.doTick();
                    if (DiveOxygenManager.readReserve(player) == 0) {
                        DiveOxygenManager.tick(player);
                    }
                    observeSubmerged();
                } else if (stage == Stage.LEAVING) {
                    player.setPos(player.getX() + 8.0D, player.getY(), player.getZ());
                    player.doTick();
                    player.doTick();
                    if (!DiveSuitEligibility.evaluate(player).submergedEyes()) {
                        stage = Stage.REFILLING;
                        previousReserve = 0;
                        observeRefill();
                    }
                } else if (stage == Stage.REFILLING) {
                    player.setDeltaMovement(Vec3.ZERO);
                    player.doTick();
                    observeRefill();
                } else if (stage == Stage.HOLDING_AIR) {
                    player.setDeltaMovement(Vec3.ZERO);
                }

                if (helper.getLevel().getGameTime() >= captureStart + 7200L) {
                    finish();
                    return;
                }
                helper.runAfterDelay(1, this::step);
            } catch (RuntimeException failure) {
                if (BfsDebugManager.status().active()) {
                    BfsDebugManager.stop("dive_lifecycle_failure");
                }
                if (!player.isRemoved()) {
                    player.remove(Entity.RemovalReason.DISCARDED);
                }
                helper.fail("continuous dive lifecycle witness failed: " + failure.getMessage());
            }
        }

        private void observeSubmerged() {
            DiveSuitEligibility.Result eligibility = DiveSuitEligibility.evaluate(player);
            helper.assertTrue(eligibility.fullSuit() && eligibility.submergedEyes(),
                    "reserve depletion must remain fully suited and eye submerged");
            int reserve = DiveOxygenManager.readReserve(player);
            if (previousReserve < 0) {
                previousReserve = reserve;
            } else if (reserve == previousReserve) {
                return;
            } else if (reserve == previousReserve - 1) {
                previousReserve = reserve;
            } else if (reserve == 0 && previousReserve == 0) {
                emptyTicks++;
                if (!sawFirstEmpty) {
                    sawFirstEmpty = true;
                    helper.assertTrue(protectedTicks == DiveOxygenManager.MAX_RESERVE_TICKS,
                            "the first empty submerged tick must follow exactly 6000 protected ticks");
                    helper.assertTrue(player.getAirSupply() == 0,
                            "vanilla air must be empty on the first custom reserve empty tick");
                    stage = Stage.LEAVING;
                }
                return;
            } else {
                helper.fail("reserve changed by more than one tick during continuous depletion, previous="
                        + previousReserve + ", current=" + reserve);
            }
            protectedTicks++;
            helper.assertTrue(reserve >= 0 && reserve <= DiveOxygenManager.MAX_RESERVE_TICKS,
                    "reserve must remain within schema bounds during depletion");
            if (reserve == 0) {
                sawFirstEmpty = true;
                helper.assertTrue(protectedTicks == DiveOxygenManager.MAX_RESERVE_TICKS,
                        "reserve must reach zero after exactly 6000 protected ticks");
                helper.assertTrue(player.getAirSupply() == 0,
                        "vanilla air must be empty when the custom reserve reaches zero");
                emptyTicks++;
                stage = Stage.LEAVING;
            }
        }

        private void observeRefill() {
            DiveSuitEligibility.Result eligibility = DiveSuitEligibility.evaluate(player);
            helper.assertTrue(eligibility.fullSuit() && !eligibility.submergedEyes(),
                    "reserve refill must occur only in real air");
            int reserve = DiveOxygenManager.readReserve(player);
            if (reserve == previousReserve + DiveOxygenManager.REAL_AIR_REFILL_TICKS) {
                refillTicks++;
                previousReserve = reserve;
            } else if (reserve == previousReserve && reserve == DiveOxygenManager.MAX_RESERVE_TICKS) {
                stage = Stage.HOLDING_AIR;
                helper.assertTrue(refillTicks == 300,
                        "real air must refill exactly 300 ticks at 20 reserve ticks per tick");
                return;
            } else {
                helper.fail("reserve refill did not advance by exactly 20 ticks, previous="
                        + previousReserve + ", current=" + reserve);
            }
            helper.assertTrue(reserve <= DiveOxygenManager.MAX_RESERVE_TICKS,
                    "reserve refill must remain capped at 6000 ticks");
            if (reserve == DiveOxygenManager.MAX_RESERVE_TICKS) {
                helper.assertTrue(refillTicks == 300,
                        "real air must reach full reserve after exactly 300 refill ticks");
                stage = Stage.HOLDING_AIR;
            }
        }

        private void finish() {
            helper.assertTrue(stage == Stage.HOLDING_AIR,
                    "the complete capture must finish after the reserve has refilled in real air");
            helper.assertTrue(protectedTicks == DiveOxygenManager.MAX_RESERVE_TICKS
                            && emptyTicks >= 1 && refillTicks == 300,
                    "the continuous witness must include 6000 protected, empty, and 300 refill ticks");
            BfsDebugManager.stop("dive_lifecycle_complete");
            BfsDebugManager.StopSummary summary = BfsDebugManager.status().lastStop();
            helper.assertTrue(!summary.incomplete() && summary.dropped() == 0,
                    "the continuous dive capture must finish complete without dropped records");
            helper.assertTrue(Files.exists(output), "the continuous dive capture must write its output file");
            if (!player.isRemoved()) {
                player.remove(Entity.RemovalReason.DISCARDED);
            }
            stage = Stage.COMPLETE;
            helper.succeed();
        }
    }
}
