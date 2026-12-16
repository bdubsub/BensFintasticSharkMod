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
            setReserve(player, 120);
            for (int t = 0; t < 20; t++) {
                DiveOxygenManager.tick(player);
            }
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 110,
                    "respiration III rebreather must halve dive suit O2 drain (10 ticks over 20 ticks), got "
                            + DiveOxygenManager.readReserve(player));

            // Move clear of the explicitly prepared water pool. A high-altitude
            // teleport can leave the test player's cached eye-fluid state stale.
            player.setPos(player.getX() + 8.0D, player.getY(), player.getZ());
            player.tick();
            helper.assertTrue(!DiveSuitEligibility.evaluate(player).submergedEyes(),
                    "the refill check must run with the player's eyes in real air");
            setReserve(player, 120);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 134,
                    "respiration closed-circuit scrubber must refill 30% slower in real air (14 ticks/tick), reserve="
                            + DiveOxygenManager.readReserve(player)
                            + ", submerged=" + DiveSuitEligibility.evaluate(player).submergedEyes());
            // Strip Respiration to verify unenchanted full-speed 20 ticks/tick surface refill too
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.DIVE_HELMET));
            setReserve(player, 120);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 140,
                    "unenchanted real air must refill the reserve by twenty ticks, reserve="
                            + DiveOxygenManager.readReserve(player));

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
                    "a bubble column above the eyes must still drain when the player is not inside it");
            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 60)
    public static void depthStriderGrantsThreeDashCellsAndVentsOxygen(GameTestHelper helper) {
        prepareWater(helper);
        Player player = makePlayer(helper, new BlockPos(3, 5, 3));
        equipFullSuit(player);
        player.getItemBySlot(EquipmentSlot.FEET).enchant(Enchantments.DEPTH_STRIDER, 3);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(DiveTravelController.maxDashCharges(player) == 3,
                    "Depth Strider III must cap dash cells at 3, got " + DiveTravelController.maxDashCharges(player));
            helper.assertTrue(DiveTravelController.availableDashCharges(player) == 3,
                    "Fresh player must start with 3/3 dash cells ready");
            player.setPos(helper.absolutePos(new BlockPos(3, 6, 3)).getCenter());
            player.setYRot(0.0F);
            player.setXRot(0.0F);
            player.setOnGround(false);
            player.setDeltaMovement(Vec3.ZERO);
            player.setSprinting(true);
            player.tick();
            setReserve(player, 1000);

            Vec3 forward = new Vec3(0.0D, 0.0D, 1.0D);
            DiveTravelController.apply(player, forward);
            helper.assertTrue(DiveTravelController.isSwimDashing(player),
                    "first dash cell must fire underwater");
            helper.assertTrue(DiveTravelController.availableDashCharges(player) == 2,
                    "starting first dash must consume 1 of 3 cells");
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 1000 - DiveTravelController.DASH_OXYGEN_COST_TICKS,
                    "each swim-dash must trade 100 ticks of O2 for burst speed, got " + DiveOxygenManager.readReserve(player));

            for (int t = 1; t < DiveTravelController.DASH_DURATION_TICKS; t++) {
                player.setPos(helper.absolutePos(new BlockPos(3, 6, 3)).getCenter());
                DiveTravelController.apply(player, forward);
            }
            for (int t = 0; t < DiveTravelController.DASH_CHAIN_GAP_TICKS; t++) {
                player.setPos(helper.absolutePos(new BlockPos(3, 6, 3)).getCenter());
                DiveTravelController.apply(player, Vec3.ZERO);
            }
            player.setSprinting(true);
            DiveTravelController.apply(player, forward);
            helper.assertTrue(DiveTravelController.isSwimDashing(player)
                            && DiveTravelController.availableDashCharges(player) == 1,
                    "second chained dash must fire immediately after chain gap");
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 1000 - 2 * DiveTravelController.DASH_OXYGEN_COST_TICKS,
                    "second dash must spend another 100 O2 ticks");

            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 60)
    public static void diveEnchantTwistsAquaAffinitySwiftSneakFeatherFallingSoulSpeed(GameTestHelper helper) {
        prepareWater(helper);
        helper.setBlock(new BlockPos(3, 0, 3), Blocks.SOUL_SAND.defaultBlockState());
        for (int y = 1; y <= 6; y++) {
            helper.setBlock(new BlockPos(3, y, 3), Blocks.BUBBLE_COLUMN.defaultBlockState());
        }
        Player player = makePlayer(helper, new BlockPos(3, 2, 3));
        equipFullSuit(player);
        BlockPos stonePos = helper.absolutePos(new BlockPos(3, 2, 3));
        helper.runAfterDelay(5, () -> {
            // 1. Floating underwater zero-penalty + Aqua Affinity +30% bonus (zero O2 cost!)
            player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
            player.tick();
            player.setOnGround(false);
            float baseFloatingWater = player.getDigSpeed(Blocks.STONE.defaultBlockState(), stonePos);
            player.setPos(helper.absolutePos(new BlockPos(5, 20, 5)).getCenter());
            player.setOnGround(true);
            float dryGrounded = player.getDigSpeed(Blocks.STONE.defaultBlockState(), stonePos);
            helper.assertTrue(Math.abs(baseFloatingWater - dryGrounded) <= 0.001F,
                    "full dive suit floating underwater must have zero mining penalty: water=" + baseFloatingWater + " dry=" + dryGrounded);

            player.getItemBySlot(EquipmentSlot.HEAD).enchant(Enchantments.AQUA_AFFINITY, 1);
            player.setPos(helper.absolutePos(new BlockPos(5, 3, 5)).getCenter());
            player.tick();
            player.setOnGround(false);
            float aquaSpeed = player.getDigSpeed(Blocks.STONE.defaultBlockState(), stonePos);
            helper.assertTrue(Math.abs(aquaSpeed - dryGrounded * 1.30F) <= 0.01F,
                    "Dive Suit + Aqua Affinity must grant +30% underwater mining speed: got " + aquaSpeed + " expected " + (dryGrounded * 1.30F));
            helper.assertTrue(DiveSuitEligibility.hasSilentUnderwaterWork(player),
                    "Dive Suit + Aqua Affinity must enable silent underwater base building");

            // 2. Swift Sneak stealth stalking & Feather Falling buoyancy math
            player.getItemBySlot(EquipmentSlot.LEGS).enchant(Enchantments.SWIFT_SNEAK, 3);
            player.setShiftKeyDown(true);
            player.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            helper.assertTrue(DiveSuitEligibility.isStealthStalking(player),
                    "crouching full suit with Swift Sneak must activate stealth stalking");
            player.setShiftKeyDown(false);
            player.setPose(net.minecraft.world.entity.Pose.STANDING);

            player.getItemBySlot(EquipmentSlot.FEET).enchant(Enchantments.FALL_PROTECTION, 4);
            helper.assertTrue(DiveTravelController.effectiveGravity(player) < DiveTravelController.GRAVITY
                            && DiveTravelController.effectiveJumpImpulse(player) > DiveTravelController.JUMP_IMPULSE,
                    "Feather Falling must soften sink gravity and boost seafloor jump arc");

            // 3. Soul Speed bubble column Vent Overcharge (2x refill + instant dash + 5s vent surge)
            player.getItemBySlot(EquipmentSlot.FEET).enchant(Enchantments.SOUL_SPEED, 1);
            player.setPos(helper.absolutePos(new BlockPos(3, 2, 3)).getCenter());
            player.tick();
            setReserve(player, 2000);
            DiveOxygenManager.tick(player);
            helper.assertTrue(DiveOxygenManager.readReserve(player) == 2000 + DiveOxygenManager.BUBBLE_COLUMN_REFILL_TICKS * 2,
                    "Soul Speed in bubble column must refill O2 2x faster, got " + DiveOxygenManager.readReserve(player));
            helper.assertTrue(DiveTravelController.hasVentSurge(player),
                    "Soul Speed in bubble column must grant 5s vent speed surge");

            player.remove(Entity.RemovalReason.DISCARDED);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 60)
    public static void bucketMarineLifePreservesVariantAndScale(GameTestHelper helper) {
        prepareWater(helper);
        var lobster = tfar.bensfintasticsharks.init.ModEntityTypes.AMERICAN_LOBSTER.create(helper.getLevel());
        helper.assertTrue(lobster != null, "American Lobster must spawn");
        lobster.setPos(helper.absolutePos(new BlockPos(3, 3, 3)).getCenter());
        lobster.setBfsVariantId(4); // Rare Red variant
        lobster.setBfsScale(1.18F);
        lobster.setCustomName(net.minecraft.network.chat.Component.literal("Pinchy"));
        helper.getLevel().addFreshEntity(lobster);

        ItemStack bucket = new ItemStack(ModItems.AMERICAN_LOBSTER_BUCKET);
        tfar.bensfintasticsharks.item.BfsMobBucketItem.saveEntityToBucket(lobster, bucket);
        lobster.discard();

        BlockPos releasePos = helper.absolutePos(new BlockPos(5, 3, 5));
        ((tfar.bensfintasticsharks.item.BfsMobBucketItem) ModItems.AMERICAN_LOBSTER_BUCKET)
                .checkExtraContent(null, helper.getLevel(), bucket, releasePos);

        var released = helper.getLevel().getEntitiesOfClass(
                tfar.bensfintasticsharks.entity.AmericanLobsterEntity.class,
                new net.minecraft.world.phys.AABB(releasePos).inflate(2.0D));
        helper.assertTrue(released.size() == 1, "Releasing bucket must spawn exactly 1 lobster");
        var out = released.get(0);
        helper.assertTrue(out.getBfsVariantId() == 4, "Released lobster must keep Red variant (4), got " + out.getBfsVariantId());
        helper.assertTrue(Math.abs(out.getBfsScale() - 1.18F) < 0.01F, "Released lobster must keep scale 1.18");
        helper.assertTrue(out.hasCustomName() && "Pinchy".equals(out.getCustomName().getString()),
                "Released lobster must preserve custom name");
        helper.assertTrue(out.isPersistenceRequired(), "Bucketed lobster must be persistent");
        out.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "bfs_dive", timeoutTicks = 60)
    public static void chumCalmsSharkAndShedToothEmbedsOnSeabed(GameTestHelper helper) {
        prepareWater(helper);
        helper.setBlock(new BlockPos(3, 0, 3), Blocks.GRAVEL.defaultBlockState());
        var shark = tfar.bensfintasticsharks.init.ModEntityTypes.GREAT_WHITE_SHARK.create(helper.getLevel());
        helper.assertTrue(shark != null, "Great White must spawn");
        BlockPos sharkPos = helper.absolutePos(new BlockPos(3, 3, 3));
        shark.setPos(sharkPos.getCenter());
        helper.getLevel().addFreshEntity(shark);

        // 1. Shed shark tooth embeds cleanly into seabed gravel as zero-TPS waterlogged block
        BlockPos placed = tfar.bensfintasticsharks.block.ShedSharkToothBlock.tryPlaceOnSeabed(
                helper.getLevel(), sharkPos,
                tfar.bensfintasticsharks.block.ShedSharkToothBlock.ToothSpecies.GREAT_WHITE,
                helper.getLevel().getRandom());
        helper.assertTrue(placed != null, "Shed shark tooth must find gravel seabed below shark");
        var toothState = helper.getLevel().getBlockState(placed);
        helper.assertTrue(toothState.is(tfar.bensfintasticsharks.init.ModBlocks.SHED_SHARK_TOOTH)
                        && toothState.getValue(tfar.bensfintasticsharks.block.ShedSharkToothBlock.WATERLOGGED)
                        && toothState.getValue(tfar.bensfintasticsharks.block.ShedSharkToothBlock.SPECIES)
                        == tfar.bensfintasticsharks.block.ShedSharkToothBlock.ToothSpecies.GREAT_WHITE,
                "Embedded tooth must be waterlogged SHED_SHARK_TOOTH with GREAT_WHITE species");

        // Right-click collects the exact Great White Tooth and restores water!
        Player collector = makePlayer(helper, new BlockPos(3, 2, 4));
        toothState.use(helper.getLevel(), collector, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(placed.getCenter(), net.minecraft.core.Direction.UP, placed, false));
        helper.assertTrue(helper.getLevel().getBlockState(placed).is(Blocks.WATER),
                "Collecting shed tooth must restore water block");
        helper.assertTrue(collector.getInventory().countItem(ModItems.GREAT_WHITE_SHARK_TOOTH) >= 1,
                "Collecting shed tooth must give Great White Shark Tooth");

        // 2. Chum scent feeds nearby shark and calms it for 45 seconds
        tfar.bensfintasticsharks.entity.ChumScentRegistry.addScent(
                helper.getLevel(), shark.position(), null,
                tfar.bensfintasticsharks.entity.ChumScentRegistry.DEFAULT_DURATION_TICKS);
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(shark.isChumSatiated() && shark.getChumSatiatedTicks() > 800,
                    "Shark near chum scent must feed and enter 45s satiated calm state");
            helper.assertTrue(!shark.canHuntTarget(collector),
                    "Chum-satiated shark must ignore nearby divers");
            shark.discard();
            collector.remove(Entity.RemovalReason.DISCARDED);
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
