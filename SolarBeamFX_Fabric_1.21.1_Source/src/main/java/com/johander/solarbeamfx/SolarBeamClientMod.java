package com.johander.solarbeamfx;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class SolarBeamClientMod implements ClientModInitializer {
    public static final String MOD_ID = "solarbeam_fx";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static int activeTicks = 0;
    private static final int MAX_DURATION_TICKS = 28; // ~1.4 seconds (charge + beam)
    private static Vec3d cachedStart = null;
    private static Vec3d cachedEnd = null;

    @Override
    public void onInitializeClient() {
        LOGGER.info("[SolarBeam FX] Inicializando renderizador 3D de Rayo Solar para Cobblemon...");

        // 1. Detecta en mensajes de combate de Cobblemon ("¡X usó Rayo Solar!" / "used Solar Beam!")
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> checkBattleMessage(message));
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> checkBattleMessage(message));

        // 2. Actualiza temporizador por tick
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (activeTicks > 0) {
                activeTicks--;
                if (activeTicks == 0) {
                    cachedStart = null;
                    cachedEnd = null;
                }
            }
        });

        // 3. Renderiza el haz volumétrico 3D en el mundo después de dibujar las entidades
        WorldRenderEvents.AFTER_ENTITIES.register(this::renderSolarBeam);
    }

    private void checkBattleMessage(Text message) {
        if (message == null) return;
        String raw = message.getString().toLowerCase(Locale.ROOT);
        if (raw.contains("rayo solar") || raw.contains("solar beam") || raw.contains("solarbeam")) {
            triggerSolarBeam();
        }
    }

    public static void triggerSolarBeam() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;

        // Busca las entidades de Cobblemon más cercanas al jugador en combate
        Box searchBox = client.player.getBoundingBox().expand(24.0);
        List<Entity> cobblemonEntities = new ArrayList<>();
        for (Entity entity : client.world.getOtherEntities(client.player, searchBox)) {
            String typeId = Registries.ENTITY_TYPE.getId(entity.getType()).toString();
            if (typeId.contains("cobblemon:pokemon")) {
                cobblemonEntities.add(entity);
            }
        }

        if (cobblemonEntities.size() >= 2) {
            cobblemonEntities.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(client.player)));
            Entity userPoke = cobblemonEntities.get(0);
            Entity targetPoke = cobblemonEntities.get(1);

            cachedStart = userPoke.getPos().add(0, userPoke.getHeight() * 0.65, 0);
            cachedEnd = targetPoke.getPos().add(0, targetPoke.getHeight() * 0.55, 0);
            activeTicks = MAX_DURATION_TICKS;
        }
    }

    private void renderSolarBeam(WorldRenderContext context) {
        if (activeTicks <= 0 || cachedStart == null || cachedEnd == null) return;

        Vec3d cameraPos = context.camera().getPos();
        MatrixStack matrices = context.matrixStack();
        if (matrices == null) return;

        float progress = 1.0f - ((float) activeTicks / (float) MAX_DURATION_TICKS);

        matrices.push();
        matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        Matrix4f matrix = matrices.peek().getPositionMatrix();
        Tessellator tessellator = Tessellator.getInstance();

        // Fase 1 (0.0 -> 0.4): Esfera de carga solar sobre el Pokémon atacante
        if (progress < 0.45f) {
            float chargeRatio = Math.min(1.0f, progress / 0.4f);
            float orbRadius = 0.25f + 0.55f * chargeRatio;
            drawGlowSphere(tessellator, matrix, cachedStart, orbRadius, 0.75f, 1.0f, 0.45f, 0.85f * chargeRatio);
            drawGlowSphere(tessellator, matrix, cachedStart, orbRadius * 0.55f, 1.0f, 1.0f, 0.90f, 0.95f * chargeRatio);
        }

        // Fase 2 (0.35 -> 1.0): Rayo láser 3D volumétrico hacia el rival + impacto
        if (progress >= 0.35f) {
            float beamProgress = (progress - 0.35f) / 0.65f;
            float fade = beamProgress > 0.75f ? (1.0f - (beamProgress - 0.75f) / 0.25f) : 1.0f;
            float pulse = 1.0f + 0.15f * (float) Math.sin(beamProgress * Math.PI * 8.0);

            // Aura exterior verde brillante
            drawVolumetricBeam(tessellator, matrix, cachedStart, cachedEnd, 0.38f * pulse * fade, 0.45f, 1.0f, 0.35f, 0.55f * fade);
            // Núcleo interior blanco-dorado intenso
            drawVolumetricBeam(tessellator, matrix, cachedStart, cachedEnd, 0.16f * pulse * fade, 1.0f, 1.0f, 0.85f, 0.95f * fade);

            // Destello de impacto en el rival
            drawGlowSphere(tessellator, matrix, cachedEnd, 0.65f * pulse * fade, 0.65f, 1.0f, 0.45f, 0.70f * fade);
            drawGlowSphere(tessellator, matrix, cachedEnd, 0.32f * pulse * fade, 1.0f, 1.0f, 0.90f, 0.95f * fade);
        }

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    private void drawVolumetricBeam(Tessellator tessellator, Matrix4f matrix, Vec3d start, Vec3d end,
                                    float radius, float r, float g, float b, float a) {
        Vec3d dir = end.subtract(start);
        if (dir.lengthSquared() < 1e-5) return;
        dir = dir.normalize();

        Vec3d up = Math.abs(dir.y) > 0.95 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0);
        Vec3d right = dir.crossProduct(up).normalize().multiply(radius);
        Vec3d orthoUp = right.crossProduct(dir).normalize().multiply(radius);

        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int segments = 12;
        for (int i = 0; i < segments; i++) {
            double a1 = (2.0 * Math.PI * i) / segments;
            double a2 = (2.0 * Math.PI * (i + 1)) / segments;

            Vec3d offset1 = right.multiply(Math.cos(a1)).add(orthoUp.multiply(Math.sin(a1)));
            Vec3d offset2 = right.multiply(Math.cos(a2)).add(orthoUp.multiply(Math.sin(a2)));

            Vec3d p1 = start.add(offset1);
            Vec3d p2 = start.add(offset2);
            Vec3d p3 = end.add(offset2);
            Vec3d p4 = end.add(offset1);

            buffer.vertex(matrix, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a);
            buffer.vertex(matrix, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a);
            buffer.vertex(matrix, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a);
            buffer.vertex(matrix, (float) p4.x, (float) p4.y, (float) p4.z).color(r, g, b, a);
        }
        BufferRenderer.drawWithGlobalProgram(buffer.end());
    }

    private void drawGlowSphere(Tessellator tessellator, Matrix4f matrix, Vec3d center,
                                float radius, float r, float g, float b, float a) {
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int stacks = 8;
        int slices = 12;
        for (int i = 0; i < stacks; i++) {
            double lat0 = Math.PI * (-0.5 + (double) i / stacks);
            double z0 = Math.sin(lat0) * radius;
            double zr0 = Math.cos(lat0) * radius;

            double lat1 = Math.PI * (-0.5 + (double) (i + 1) / stacks);
            double z1 = Math.sin(lat1) * radius;
            double zr1 = Math.cos(lat1) * radius;

            for (int j = 0; j < slices; j++) {
                double lng0 = 2 * Math.PI * (double) j / slices;
                double x0 = Math.cos(lng0);
                double y0 = Math.sin(lng0);

                double lng1 = 2 * Math.PI * (double) (j + 1) / slices;
                double x1 = Math.cos(lng1);
                double y1 = Math.sin(lng1);

                buffer.vertex(matrix, (float) (center.x + x0 * zr0), (float) (center.y + z0), (float) (center.z + y0 * zr0)).color(r, g, b, a);
                buffer.vertex(matrix, (float) (center.x + x1 * zr0), (float) (center.y + z0), (float) (center.z + y1 * zr0)).color(r, g, b, a);
                buffer.vertex(matrix, (float) (center.x + x1 * zr1), (float) (center.y + z1), (float) (center.z + y1 * zr1)).color(r, g, b, a);
                buffer.vertex(matrix, (float) (center.x + x0 * zr1), (float) (center.y + z1), (float) (center.z + y0 * zr1)).color(r, g, b, a);
            }
        }
        BufferRenderer.drawWithGlobalProgram(buffer.end());
    }
}
