package net.playjfg.koth.game;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.playjfg.koth.config.KothConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Renders razor-sharp glowing concentric square waves using BlockDisplay entities
 * that smoothly travel from the outer border toward the center of the KoTH zone.
 */
public final class KothZoneDisplay {

    /** A ring travels from the border to the middle in so many steps. */
    private static final int CYCLE = 20;
    /** So many steps are sent as one long movement. The players' games do the rest, and it looks just the same. */
    private static final int GLIDE = 5;

    private final Plugin plugin;
    private final KothConfig config;
    private final BoundingBox box;
    private final Location center;
    private final BooleanSupplier isHeld;

    private final List<BlockDisplay> allDisplays = new ArrayList<>();
    private final List<SquareFrame> waveFrames = new ArrayList<>();
    // Replace `private @Nullable SquareFrame outerBorder;` with:
    private @Nullable WallBorder outerWall;
    private final List<TextDisplay> wallDisplays = new ArrayList<>();
    private @Nullable ScheduledTask animationTask;
    private int phaseStep = 0;
    /** The rings start somewhere in the middle of a long movement. */
    private boolean moving;
    private List<BlockData> unclaimedBlocks = List.of(), heldBlocks = List.of();

    public KothZoneDisplay(
            @NotNull Plugin plugin,
            @NotNull KothConfig config,
            @NotNull BoundingBox box,
            @NotNull Location center,
            @NotNull BooleanSupplier isHeld
    ) {
        this.plugin = plugin;
        this.config = config;
        this.box = box;
        this.center = center;
        this.isHeld = isHeld;
    }

    public void start() {
        if (!config.display.enabled) return;
        World world = center.getWorld();
        if (world == null) return;

        unclaimedBlocks = resolvePalette(false);
        heldBlocks = resolvePalette(true);
        float width = Math.max(0.05f, config.display.lineWidth);
        double floorY = box.getMinY() + 0.02;

        // 1. Tall translucent outer wall (two stacked bands for the gradient fade effect)
        outerWall = spawnWallBorder(world, box.getMinY());
        outerWall.updateColor(false);

        // 2. Concentric wave rings that animate inward toward the center
        int rings = Math.max(1, config.display.waveRings);
        for (int i = 0; i < rings; i++) {
            BlockData mat = unclaimedBlocks.get(i % unclaimedBlocks.size());
            SquareFrame frame = spawnFrame(world, floorY + 0.005 * (i + 1), width, mat);
            waveFrames.add(frame);
        }
        for (int i = 0; i < rings; i++) moveRing(i, step(i), 0);

        int stepTicks = Math.max(2, config.display.stepTicks);
        animationTask = Bukkit.getRegionScheduler().runAtFixedRate(plugin, center, task -> tickWave(stepTicks), 1L, stepTicks);
    }

    private void tickWave(int stepTicks) {
        if(animationTask == null) return;
        boolean held = isHeld.getAsBoolean();
        List<BlockData> palette = held ? heldBlocks : unclaimedBlocks;
        if (outerWall != null) {
            outerWall.updateColor(held);
        }

        phaseStep = (phaseStep + 1) % CYCLE;
        boolean first = !moving;
        moving = true;
        for (int i = 0; i < waveFrames.size(); i++) {
            waveFrames.get(i).setMaterial(palette.get(i % palette.size()));

            double step = step(i);
            int whole = (int) step;
            if (whole == 0) {
                // Snap back to outer edge without interpolation when wrapping around
                moveRing(i, step, 0);
            } else if (first || (whole - 1) % GLIDE == 0) {
                int steps = Math.min(GLIDE - (whole - 1) % GLIDE, CYCLE - whole);
                moveRing(i, step - 1 + steps, steps * stepTicks);
            }
        }
    }

    /** How far a ring is on its way. Each one is evenly offset in the wave cycle. */
    private double step(int ring) {
        return (phaseStep + ring * (CYCLE / (double) waveFrames.size())) % CYCLE;
    }

    private void moveRing(int ring, double step, int interpTicks) {
        double maxInset = Math.min(box.getWidthX(), box.getWidthZ()) / 2.0 - 0.5;
        if (maxInset <= 0.5) return;
        double inset = step / CYCLE * maxInset;
        waveFrames.get(ring).setBounds(
                box.getMinX() + inset,
                box.getMinZ() + inset,
                box.getMaxX() - inset,
                box.getMaxZ() - inset,
                interpTicks
        );
    }

    public void stop() {
        ScheduledTask task = this.animationTask;
        this.animationTask = null;
        if (task != null) {
            task.cancel();
        }

        List<BlockDisplay> blocksToRemove = new ArrayList<>(allDisplays);
        List<TextDisplay> wallsToRemove = new ArrayList<>(wallDisplays);
        allDisplays.clear();
        wallDisplays.clear();
        waveFrames.clear();
        outerWall = null;

        if (blocksToRemove.isEmpty() && wallsToRemove.isEmpty()) return;

        Runnable cleanup = () -> {
            for (BlockDisplay display : blocksToRemove) {
                if (display.isValid()) {
                    display.remove();
                }
            }
            for (TextDisplay display : wallsToRemove) {
                if (display.isValid()) {
                    display.remove();
                }
            }
        };

        if (plugin.isEnabled()) {
            Bukkit.getRegionScheduler().execute(plugin, center, cleanup);
        } else {
            cleanup.run();
        }
    }


    private SquareFrame spawnFrame(@NotNull World world, double y, float lineWidth, @NotNull BlockData data) {
        Location origin = new Location(world, box.getMinX(), y, box.getMinZ());
        BlockDisplay north = spawnStrip(world, origin, data);
        BlockDisplay south = spawnStrip(world, origin, data);
        BlockDisplay west = spawnStrip(world, origin, data);
        BlockDisplay east = spawnStrip(world, origin, data);
        allDisplays.addAll(List.of(north, south, west, east));
        return new SquareFrame(north, south, west, east, lineWidth, box.getMinX(), box.getMinZ());
    }

    private BlockDisplay spawnStrip(@NotNull World world, @NotNull Location origin, @NotNull BlockData data) {
        return world.spawn(origin, BlockDisplay.class, display -> {
            display.setBlock(data);
            display.setBrightness(new Display.Brightness(15, 15)); // fullbright neon glow
            display.setShadowRadius(0f);
            display.setShadowStrength(0f);
            display.setViewRange(1.5f);
            display.setInterpolationDelay(0);
            display.setPersistent(false);
        });
    }

    private List<BlockData> resolvePalette(boolean held) {
        List<String> raw = held ? config.display.heldBlocks : config.display.unclaimedBlocks;
        List<BlockData> blocks = new ArrayList<>();
        if (raw != null) {
            for (String name : raw) {
                Material mat = Material.matchMaterial(name);
                if (mat != null && mat.isBlock()) {
                    blocks.add(mat.createBlockData());
                }
            }
        }
        if (blocks.isEmpty()) {
            blocks.add(Material.LIME_CONCRETE.createBlockData());
            blocks.add(Material.WHITE_CONCRETE.createBlockData());
        }
        return blocks;
    }

    /** Four BlockDisplay strips forming one rectangular frame. */
    private static final class SquareFrame {
        final BlockDisplay north, south, west, east;
        final float width;
        final double originX, originZ;
        private BlockData currentData;

        SquareFrame(BlockDisplay north, BlockDisplay south, BlockDisplay west, BlockDisplay east,
                    float width, double originX, double originZ) {
            this.north = north;
            this.south = south;
            this.west = west;
            this.east = east;
            this.width = width;
            this.originX = originX;
            this.originZ = originZ;
        }

        void setMaterial(@NotNull BlockData data) {
            if (data.equals(currentData)) return;
            currentData = data;
            north.setBlock(data);
            south.setBlock(data);
            west.setBlock(data);
            east.setBlock(data);
        }

        void setBounds(double minX, double minZ, double maxX, double maxZ, int interpTicks) {
            float lenX = (float) Math.max(0.1, maxX - minX);
            float lenZ = (float) Math.max(0.1, maxZ - minZ);
            float height = 0.04f;

            float relMinX = (float) (minX - originX);
            float relMinZ = (float) (minZ - originZ);
            float relMaxX = (float) (maxX - originX);
            float relMaxZ = (float) (maxZ - originZ);

            // North & South edges (run along X)
            updateStrip(north, relMinX, relMinZ, lenX, height, width, interpTicks);
            updateStrip(south, relMinX, relMaxZ - width, lenX, height, width, interpTicks);

            // West & East edges (run along Z, trimmed inside North/South so corners don't z-fight)
            float innerZ = Math.max(0.05f, lenZ - (width * 2));
            updateStrip(west, relMinX, relMinZ + width, width, height, innerZ, interpTicks);
            updateStrip(east, relMaxX - width, relMinZ + width, width, height, innerZ, interpTicks);
        }

        private void updateStrip(BlockDisplay d, float tx, float tz, float sx, float sy, float sz, int interpTicks) {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(interpTicks);
            d.setTransformation(new Transformation(
                    new Vector3f(tx, 0f, tz),
                    new AxisAngle4f(),
                    new Vector3f(sx, sy, sz),
                    new AxisAngle4f()
            ));
        }
    }
    private WallBorder spawnWallBorder(@NotNull World world, double baseY) {
        float totalH = Math.max(0.2f, config.display.wallHeight);
        float bottomH = totalH * 0.45f; // denser lower band
        float topH = totalH * 0.55f;    // fainter upper band

        double minX = box.getMinX(), maxX = box.getMaxX();
        double minZ = box.getMinZ(), maxZ = box.getMaxZ();
        float lenX = (float) (maxX - minX);
        float lenZ = (float) (maxZ - minZ);

        List<TextDisplay> bottomPanels = new ArrayList<>();
        List<TextDisplay> topPanels = new ArrayList<>();

        // North wall (facing inward +Z, yaw = 0) & outward (-Z, yaw = 180)
        bottomPanels.add(spawnWallQuad(world, minX, baseY, minZ , lenX, bottomH, 0f));
        bottomPanels.add(spawnWallQuad(world, maxX, baseY, minZ , lenX, bottomH, 180f));
        topPanels.add(spawnWallQuad(world, minX, baseY + bottomH, minZ , lenX, topH, 0f));
        topPanels.add(spawnWallQuad(world, maxX, baseY + bottomH, minZ , lenX, topH, 180f));

        // South wall
        bottomPanels.add(spawnWallQuad(world, maxX, baseY, maxZ , lenX, bottomH, 180f));
        bottomPanels.add(spawnWallQuad(world, minX, baseY, maxZ , lenX, bottomH, 0f));
        topPanels.add(spawnWallQuad(world, maxX, baseY + bottomH, maxZ , lenX, topH, 180f));
        topPanels.add(spawnWallQuad(world, minX, baseY + bottomH, maxZ , lenX, topH, 0f));

        // West wall
        bottomPanels.add(spawnWallQuad(world, minX , baseY, maxZ, lenZ, bottomH, -90f));
        bottomPanels.add(spawnWallQuad(world, minX , baseY, minZ, lenZ, bottomH, 90f));
        topPanels.add(spawnWallQuad(world, minX , baseY + bottomH, maxZ, lenZ, topH, -90f));
        topPanels.add(spawnWallQuad(world, minX , baseY + bottomH, minZ, lenZ, topH, 90f));

        // East wall
        bottomPanels.add(spawnWallQuad(world, maxX , baseY, minZ, lenZ, bottomH, 90f));
        bottomPanels.add(spawnWallQuad(world, maxX , baseY, maxZ, lenZ, bottomH, -90f));
        topPanels.add(spawnWallQuad(world, maxX , baseY + bottomH, minZ, lenZ, topH, 90f));
        topPanels.add(spawnWallQuad(world, maxX , baseY + bottomH, maxZ, lenZ, topH, -90f));

        wallDisplays.addAll(bottomPanels);
        wallDisplays.addAll(topPanels);
        return new WallBorder(bottomPanels, topPanels);
    }

    private TextDisplay spawnWallQuad(
            @NotNull World world, double x, double y, double z,
            float widthBlocks, float heightBlocks, float yaw
    ) {
        Location loc = new Location(world, x, y, z, yaw, 0f);
        return world.spawn(loc, TextDisplay.class, display -> {
            display.text(net.kyori.adventure.text.Component.text(" "));
            display.setBillboard(Display.Billboard.FIXED);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setShadowed(false);
            display.setSeeThrough(false);
            display.setDefaultBackground(false);
            display.setLineWidth(Integer.MAX_VALUE);
            display.setViewRange(1.5f);
            display.setPersistent(false);


            // Scale a single space background quad to exact block width & height, anchored at bottom-left
            // " " background = 5px wide * 0.025 = 0.125 blocks per unit scale -> 8x per block
            float scaleX = widthBlocks * 8f;
            float scaleY = heightBlocks * 4f;
            display.setTransformation(new Transformation(
                    new Vector3f(scaleX * 0.05f, 0f, 0f),
                    new AxisAngle4f(),
                    new Vector3f(scaleX, scaleY, 1f),
                    new AxisAngle4f()
            ));
        });
    }

    private static org.bukkit.Color parseHexWithAlpha(@NotNull String hex, int alpha) {
        String clean = hex.startsWith("#") ? hex.substring(1) : hex;
        int clampedAlpha = Math.max(0, Math.min(255, alpha));
        try {
            int rgb = Integer.parseInt(clean, 16);
            return org.bukkit.Color.fromARGB(clampedAlpha, (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
        } catch (NumberFormatException ex) {
            return org.bukkit.Color.fromARGB(clampedAlpha, 155, 48, 255);
        }
    }

    private final class WallBorder {
        final List<TextDisplay> bottomPanels;
        final List<TextDisplay> topPanels;
        private boolean lastHeldState;
        private boolean initialized = false;

        WallBorder(List<TextDisplay> bottomPanels, List<TextDisplay> topPanels) {
            this.bottomPanels = bottomPanels;
            this.topPanels = topPanels;
        }

        void updateColor(boolean held) {
            if (initialized && held == lastHeldState) return;
            initialized = true;
            lastHeldState = held;

            String hex = held ? config.display.heldWallColor : config.display.unclaimedWallColor;
            org.bukkit.Color bottomColor = parseHexWithAlpha(hex, config.display.wallBottomAlpha);
            org.bukkit.Color topColor = parseHexWithAlpha(hex, config.display.wallTopAlpha);

            for (TextDisplay d : bottomPanels) {
                if (d.isValid()) d.setBackgroundColor(bottomColor);
            }
            for (TextDisplay d : topPanels) {
                if (d.isValid()) d.setBackgroundColor(topColor);
            }
        }
    }

}

