package org.aevora.pocket;

import java.util.Random;

/** Chooses a walking destination within the safe overlay bounds. */
final class PetWalk {
    final int dx, dy;

    private PetWalk(int dx, int dy) {
        this.dx = dx;
        this.dy = dy;
    }

    static PetWalk choose(int x, int y, int maxX, int maxY, int spriteHeight, Random random) {
        if (maxX > 0 && maxY > 0) {
            // Pick a bearing first to keep all directions available on portrait displays.
            for (int attempt = 0; attempt < 32; attempt++) {
                double angle = random.nextDouble() * 2 * Math.PI;
                double vx = Math.cos(angle), vy = Math.sin(angle);
                double roomX = vx == 0 ? Double.POSITIVE_INFINITY : (vx > 0 ? maxX - x : -x) / vx;
                double roomY = vy == 0 ? Double.POSITIVE_INFINITY : (vy > 0 ? maxY - y : -y) / vy;
                double room = Math.min(roomX, roomY);
                if (room < spriteHeight * 0.75) continue;
                // Occasionally walk right up to a usable edge.
                double distance = random.nextInt(4) == 0 ? room : room * (0.5 + 0.5 * random.nextDouble());
                return new PetWalk((int)Math.round(vx * distance), (int)Math.round(vy * distance));
            }
        }
        // A large avatar can leave enough room on only one axis.
        int across = x < maxX - x ? maxX - x : -x;
        int down = y < maxY - y ? maxY - y : -y;
        return Math.abs(across) > Math.abs(down) ? new PetWalk(across, 0) : new PetWalk(0, down);
    }
}
