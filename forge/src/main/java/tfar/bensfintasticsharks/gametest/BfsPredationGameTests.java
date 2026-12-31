package tfar.bensfintasticsharks.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.tslat.smartbrainlib.util.BrainUtils;
import tfar.bensfintasticsharks.entity.AbstractSharkEntity;
import tfar.bensfintasticsharks.entity.BlackSeaNettleJellyfishEntity;
import tfar.bensfintasticsharks.entity.GreenSeaTurtleEntity;
import tfar.bensfintasticsharks.entity.OrcaEntity;
import tfar.bensfintasticsharks.entity.SharkGrabber;
import tfar.bensfintasticsharks.entity.TigerSharkEntity;
import tfar.bensfintasticsharks.gore.GoreWaterBoundary;
import tfar.bensfintasticsharks.init.ModEntityTypes;

@GameTestHolder("bfspredation")
@PrefixGameTestTemplate(false)
public final class BfsPredationGameTests {

    private BfsPredationGameTests() {
    }

    @GameTest(template = "bfsgametests.empty", batch = "gore_water_boundary", timeoutTicks = 30)
    public static void oversizedBloodParticlesCannotSpawnInShallowWater(GameTestHelper helper) {
        BlockPos shallow = new BlockPos(3, 2, 3);
        helper.setBlock(shallow.below(), Blocks.STONE);
        helper.setBlock(shallow, Blocks.WATER);
        helper.setBlock(shallow.above(), Blocks.AIR);
        BlockPos water = helper.absolutePos(shallow);
        double x = water.getX() + 0.5D;
        double y = water.getY() + 0.5D;
        double z = water.getZ() + 0.5D;

        double rejected = GoreWaterBoundary.submergedCenter(helper.getLevel(), x, y, z, 1.0F);
        helper.assertTrue(Double.isNaN(rejected), "an oversized kill particle must be rejected before rendering");
        double accepted = GoreWaterBoundary.submergedCenter(helper.getLevel(), x, y + 0.5D, z, 0.1F);
        helper.assertTrue(accepted >= water.getY() && accepted < y + 0.5D,
                "a smaller particle above the surface must be lowered into water");
        helper.succeed();
    }

    @GameTest(template = "bfsgametests.empty", batch = "bfs_predation", timeoutTicks = 30)
    public static void sharkEatenPreyDoesNotDropItsItem(GameTestHelper helper) {
        AbstractSharkEntity<?> shark = helper.spawn(ModEntityTypes.GREAT_WHITE_SHARK, new BlockPos(3, 2, 3));
        shark.setNoAi(true);
        Mob cod = helper.spawn(EntityType.COD, new BlockPos(4, 2, 3));
        cod.setNoAi(true);
        AABB area = new AABB(0, 0, 0, 8, 6, 8).move(helper.absolutePos(BlockPos.ZERO));

        helper.runAfterDelay(2, () -> {
            try {
                cod.hurt(helper.getLevel().damageSources().mobAttack(shark), cod.getHealth() + 1.0F);
                helper.assertTrue(cod.isDeadOrDying(), "the shark must kill the prey before loot is checked");
                helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).isEmpty(),
                        "fish killed by a BFS shark must be fully eaten and leave no item drops");
            } finally {
                shark.remove(Entity.RemovalReason.DISCARDED);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_bleed_dot", timeoutTicks = 140)
    public static void sharkBiteAppliesSlowBleedDamageOverTime(GameTestHelper helper) {
        fillWaterTank(helper, 2, 10, 2, 7, 2, 10);
        AbstractSharkEntity<?> shark = helper.spawn(ModEntityTypes.GREAT_WHITE_SHARK, new BlockPos(4, 4, 4));
        shark.setNoAi(true);
        Mob victim = helper.spawn(EntityType.DROWNED, new BlockPos(7, 4, 4));
        victim.setNoAi(true);
        victim.setNoGravity(true);
        var maxHealth = victim.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(40.0D);
        victim.setHealth(40.0F);

        helper.runAfterDelay(2, () -> {
            victim.hurt(helper.getLevel().damageSources().mobAttack(shark), 4.0F);
            float postBiteHealth = victim.getHealth();
            helper.assertTrue(postBiteHealth < 40.0F, "initial shark bite must damage victim");
            helper.runAfterDelay(10, () -> {
                helper.assertTrue(Math.abs(victim.getHealth() - postBiteHealth) < 0.001F,
                        "slow bleed must not burst immediately after the bite, health=" + victim.getHealth());
                helper.runAfterDelay(85, () -> {
                    float bledHealth = victim.getHealth();
                    shark.discard();
                    victim.discard();
                    helper.assertTrue(bledHealth < postBiteHealth - 0.5F,
                            "shark bite must slowly deal bleed damage over time, postBite=" + postBiteHealth
                                    + ", after95t=" + bledHealth);
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_turtle_crawl", timeoutTicks = 100)
    public static void greenSeaTurtleCrawlsAcrossDryLand(GameTestHelper helper) {
        for (int x = 1; x <= 18; x++) {
            for (int z = 1; z <= 12; z++) {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.SAND);
                for (int y = 3; y <= 8; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        GreenSeaTurtleEntity turtle = helper.spawn(ModEntityTypes.GREEN_SEA_TURTLE, new BlockPos(3, 3, 6));
        Vec3 goal = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(14, 3, 6)));

        helper.runAfterDelay(3, () -> {
            Vec3 start = turtle.position();
            BrainUtils.setMemory(turtle.getBrain(), MemoryModuleType.WALK_TARGET, new WalkTarget(goal, 1.0F, 1));
            turtle.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0D);
            helper.runAfterDelay(55, () -> {
                double moved = turtle.position().subtract(start).horizontalDistance();
                boolean inWater = turtle.isInWaterOrBubble();
                turtle.discard();
                helper.assertTrue(!inWater && moved > 0.85D,
                        "Green Sea Turtle must crawl across dry land toward its walk target, moved=" + moved);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_orca_beached", timeoutTicks = 1350)
    public static void beachedOrcaDoesNotBreachOnLand(GameTestHelper helper) {
        for (int x = 2; x <= 16; x++) {
            for (int z = 2; z <= 16; z++) {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.SAND);
                for (int y = 3; y <= 20; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        OrcaEntity orca = helper.spawn(ModEntityTypes.ORCA, new BlockPos(9, 3, 9));
        pollBeachedOrcaNeverBreaches(helper, orca, 1260);
    }

    private static void pollBeachedOrcaNeverBreaches(GameTestHelper helper, OrcaEntity orca, int remainingTicks) {
        helper.runAfterDelay(1, () -> {
            orca.setAirSupply(700);
            if (orca.isBreaching()) {
                orca.discard();
                helper.fail("Beached Orca triggered a breach while grounded on dry land");
                return;
            }
            if (remainingTicks <= 0) {
                orca.discard();
                helper.succeed();
                return;
            }
            pollBeachedOrcaNeverBreaches(helper, orca, remainingTicks - 1);
        });
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_tiger_grab", timeoutTicks = 500)
    public static void tigerSharkBiteTimingAndGrabThrashLifecycle(GameTestHelper helper) {
        fillWaterTank(helper, 2, 18, 2, 10, 2, 18);
        TigerSharkEntity shark = helper.spawn(ModEntityTypes.TIGER_SHARK, new BlockPos(8, 5, 8));
        Mob prey = helper.spawn(EntityType.DROWNED, new BlockPos(9, 5, 8));
        prey.setNoAi(true);
        prey.setNoGravity(true);
        var maxHealth = prey.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(300.0D);
        prey.setHealth(300.0F);
        shark.getBrain().removeAllBehaviors();

        if (!(((AbstractSharkEntity) shark) instanceof SharkGrabber grabber)) {
            shark.discard();
            prey.discard();
            helper.fail("TigerSharkEntity must implement SharkGrabber so it can grab and thrash prey");
            return;
        }
        if (shark.getParams().biteCooldownTicks() < 26) {
            shark.discard();
            prey.discard();
            helper.fail("TigerSharkEntity bite cooldown must not outpace its 1.125s bite animation, actual="
                    + shark.getParams().biteCooldownTicks());
            return;
        }

        float initialHealth = prey.getHealth();
        shark.setTarget(prey);
        shark.setSharkState(AbstractSharkEntity.SharkState.HOSTILE);
        shark.setStateTimer(400);

        helper.runAfterDelay(8, () -> {
            if (prey.getHealth() < initialHealth) {
                shark.discard();
                prey.discard();
                helper.fail("Tiger shark dealt bite damage before its 12-tick jaw snap frame");
                return;
            }
            pollTigerGrabAndThrash(helper, shark, grabber, prey, 360);
        });
    }

    private static void pollTigerGrabAndThrash(GameTestHelper helper, TigerSharkEntity shark, SharkGrabber grabber,
                                               Mob prey, int remainingTicks) {
        helper.runAfterDelay(1, () -> {
            Vec3 anchor = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 5, 8)));
            shark.setPos(anchor.x, anchor.y, anchor.z);
            shark.setDeltaMovement(Vec3.ZERO);
            if (!prey.isPassenger()) {
                shark.setTarget(prey);
                shark.setSharkState(AbstractSharkEntity.SharkState.HOSTILE);
                shark.setStateTimer(400);
                prey.setPos(anchor.x + 1.1D, anchor.y, anchor.z);
                prey.setDeltaMovement(Vec3.ZERO);
            }
            if (prey.getVehicle() == shark && grabber.getGrabTimer() > 0) {
                float healthAtGrab = prey.getHealth();
                helper.runAfterDelay(25, () -> {
                    float healthAfterThrash = prey.getHealth();
                    grabber.releaseGrabPassengers();
                    boolean released = !prey.isPassenger() && grabber.getGrabTimer() == 0;
                    shark.discard();
                    prey.discard();
                    helper.assertTrue(healthAfterThrash < healthAtGrab,
                            "Tiger shark thrash must deal periodic damage while holding prey");
                    helper.assertTrue(released, "Tiger shark grab release must dismount passenger and clear timer");
                    helper.succeed();
                });
                return;
            }
            if (remainingTicks <= 0) {
                shark.discard();
                prey.discard();
                helper.fail("Tiger shark never grabbed prey across real bites");
                return;
            }
            pollTigerGrabAndThrash(helper, shark, grabber, prey, remainingTicks - 1);
        });
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_jellyfish_flee", timeoutTicks = 120)
    public static void sharkStungByJellyfishFleesInsteadOfRetaliating(GameTestHelper helper) {
        fillWaterTank(helper, 2, 34, 2, 14, 2, 34);
        TigerSharkEntity shark = helper.spawn(ModEntityTypes.TIGER_SHARK, new BlockPos(18, 7, 18));
        BlackSeaNettleJellyfishEntity jellyfish = helper.spawn(ModEntityTypes.BLACK_SEA_NETTLE_JELLYFISH,
                new BlockPos(18, 8, 18));
        jellyfish.setNoAi(true);
        jellyfish.setNoGravity(true);

        helper.runAfterDelay(3, () -> {
            Vec3 jellyPos = jellyfish.position();
            shark.hurt(helper.getLevel().damageSources().mobAttack(jellyfish), 1.0F);
            if (shark.getTarget() == jellyfish || !shark.isFleeing()
                    || shark.getSharkState() == AbstractSharkEntity.SharkState.HOSTILE) {
                LivingEntity target = shark.getTarget();
                boolean fleeing = shark.isFleeing();
                var state = shark.getSharkState();
                shark.discard();
                jellyfish.discard();
                helper.fail("Shark stung by jellyfish must flee instead of retaliating, target=" + target
                        + ", fleeing=" + fleeing + ", state=" + state);
                return;
            }
            helper.runAfterDelay(45, () -> {
                double separation = shark.position().subtract(jellyPos).horizontalDistance();
                LivingEntity target = shark.getTarget();
                shark.discard();
                jellyfish.discard();
                helper.assertTrue(target == null && separation > 3.0D,
                        "Shark stung by jellyfish must swim away from the area, separation=" + separation);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_pursuit_over", timeoutTicks = 240)
    public static void sharkPursuitSwimsOverSubmergedWallBeforeContact(GameTestHelper helper) {
        fillWaterTank(helper, 2, 22, 2, 16, 2, 28);
        for (int x = 2; x <= 22; x++) {
            for (int y = 2; y <= 6; y++) {
                helper.setBlock(new BlockPos(x, y, 13), Blocks.STONE);
                helper.setBlock(new BlockPos(x, y, 14), Blocks.STONE);
            }
        }
        AbstractSharkEntity<?> shark = helper.spawn(ModEntityTypes.GREAT_WHITE_SHARK, new BlockPos(12, 4, 6));
        Mob prey = spawnStationaryPrey(helper, new BlockPos(12, 4, 21));
        shark.setTarget(prey);
        shark.setSharkState(AbstractSharkEntity.SharkState.HOSTILE);
        shark.setStateTimer(300);
        pollObstaclePursuitSuccess(helper, shark, prey, "submerged_wall_over", 190);
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_pursuit_under", timeoutTicks = 240)
    public static void sharkPursuitSwimsUnderHangingOverhangBeforeContact(GameTestHelper helper) {
        fillWaterTank(helper, 2, 22, 2, 16, 2, 28);
        for (int x = 2; x <= 22; x++) {
            for (int y = 8; y <= 16; y++) {
                helper.setBlock(new BlockPos(x, y, 13), Blocks.STONE);
                helper.setBlock(new BlockPos(x, y, 14), Blocks.STONE);
            }
        }
        AbstractSharkEntity<?> shark = helper.spawn(ModEntityTypes.GREAT_WHITE_SHARK, new BlockPos(12, 11, 6));
        Mob prey = spawnStationaryPrey(helper, new BlockPos(12, 11, 21));
        shark.setTarget(prey);
        shark.setSharkState(AbstractSharkEntity.SharkState.HOSTILE);
        shark.setStateTimer(300);
        pollObstaclePursuitSuccess(helper, shark, prey, "hanging_overhang_under", 190);
    }

    @GameTest(template = "bfsgametests.empty", batch = "rc6_pursuit_around", timeoutTicks = 240)
    public static void sharkPursuitSwimsAroundFullHeightPillarBeforeContact(GameTestHelper helper) {
        fillWaterTank(helper, 2, 24, 2, 16, 2, 28);
        for (int x = 11; x <= 13; x++) {
            for (int y = 2; y <= 16; y++) {
                helper.setBlock(new BlockPos(x, y, 13), Blocks.STONE);
                helper.setBlock(new BlockPos(x, y, 14), Blocks.STONE);
            }
        }
        AbstractSharkEntity<?> shark = helper.spawn(ModEntityTypes.GREAT_WHITE_SHARK, new BlockPos(12, 8, 6));
        Mob prey = spawnStationaryPrey(helper, new BlockPos(12, 8, 21));
        shark.setTarget(prey);
        shark.setSharkState(AbstractSharkEntity.SharkState.HOSTILE);
        shark.setStateTimer(300);
        pollObstaclePursuitSuccess(helper, shark, prey, "full_height_pillar_around", 190);
    }

    private static Mob spawnStationaryPrey(GameTestHelper helper, BlockPos pos) {
        Mob prey = helper.spawn(EntityType.DROWNED, pos);
        prey.setNoAi(true);
        prey.setNoGravity(true);
        var maxHp = prey.getAttribute(Attributes.MAX_HEALTH);
        if (maxHp != null) maxHp.setBaseValue(100.0D);
        prey.setHealth(100.0F);
        return prey;
    }

    private static void pollObstaclePursuitSuccess(GameTestHelper helper, AbstractSharkEntity<?> shark,
                                                   Mob prey, String scenario, int remainingTicks) {
        helper.runAfterDelay(1, () -> {
            prey.setDeltaMovement(Vec3.ZERO);
            double dist = shark.distanceTo(prey);
            boolean passedObstacle = shark.getZ() > helper.absolutePos(new BlockPos(12, 8, 15)).getZ()
                    && dist <= 4.0D;
            boolean bitPrey = prey.getHealth() < 100.0F;
            if (passedObstacle || bitPrey) {
                shark.discard();
                prey.discard();
                helper.succeed();
                return;
            }
            if (remainingTicks <= 0) {
                Vec3 sharkPos = shark.position();
                Vec3 preyPos = prey.position();
                shark.discard();
                prey.discard();
                helper.fail("Shark got stuck during obstacle pursuit (" + scenario + "), sharkPos="
                        + sharkPos + ", preyPos=" + preyPos + ", dist=" + dist);
                return;
            }
            pollObstaclePursuitSuccess(helper, shark, prey, scenario, remainingTicks - 1);
        });
    }

    private static void fillWaterTank(GameTestHelper helper, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int z = minZ - 1; z <= maxZ + 1; z++) {
                helper.setBlock(new BlockPos(x, minY - 1, z), Blocks.STONE);
                for (int y = minY; y <= maxY; y++) {
                    boolean wall = x == minX - 1 || x == maxX + 1 || z == minZ - 1 || z == maxZ + 1;
                    helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.WATER);
                }
                helper.setBlock(new BlockPos(x, maxY + 1, z), Blocks.AIR);
            }
        }
    }
}
