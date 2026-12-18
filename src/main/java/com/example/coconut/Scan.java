package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.function.Predicate;

/** Scans loaded chunks for blocks. Skips whole 16x16x16 sections that can't contain a match or are outside the Y range. */
final class Scan {
    interface Visitor {
        void hit(BlockPos pos, BlockState state);
    }

    private Scan() {
    }

    /** Scans one already-loaded chunk. Only reads data the server has sent to this client. */
    static void chunk(LevelChunk chunk, int cx, int cz, int minY, int maxY, Predicate<BlockState> pred, Visitor visitor) {
        LevelChunkSection[] sections = chunk.getSections();
        int minSection = chunk.getMinSectionY();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            int baseY = (minSection + i) << 4;
            if (baseY + 15 < minY || baseY > maxY) continue;
            if (s.hasOnlyAir() || !s.maybeHas(pred)) continue;
            for (int y = 0; y < 16; y++) {
                int wy = baseY + y;
                if (wy < minY || wy > maxY) continue;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState st = s.getBlockState(x, y, z);
                        if (pred.test(st)) visitor.hit(new BlockPos((cx << 4) + x, wy, (cz << 4) + z), st);
                    }
                }
            }
        }
    }

    static void blocks(Minecraft c, int chunkRadius, Predicate<BlockState> pred, Visitor visitor) {
        LocalPlayer p = c.player;
        int pcx = p.blockPosition().getX() >> 4;
        int pcz = p.blockPosition().getZ() >> 4;
        for (int cx = pcx - chunkRadius; cx <= pcx + chunkRadius; cx++) {
            for (int cz = pcz - chunkRadius; cz <= pcz + chunkRadius; cz++) {
                LevelChunk chunk = c.level.getChunkSource().getChunkNow(cx, cz);
                if (chunk != null) chunk(chunk, cx, cz, Integer.MIN_VALUE, Integer.MAX_VALUE, pred, visitor);
            }
        }
    }
}
