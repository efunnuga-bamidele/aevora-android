package org.aevora.pocket;

import java.util.Random;

final class PetWalkTests {
    public static void main(String[] args) {
        Random random = new Random(17);
        checkRoaming(300, 600, random);
        checkRoaming(600, 300, random);
        checkNarrowBounds(random);
        System.out.println("Avatar walking passed in portrait, landscape and single-axis bounds");
    }

    private static void checkRoaming(int width, int height, Random random) {
        int startX = width / 2;
        int startY = height / 2;
        int bearings = 0;
        int edges = 0;
        for (int i = 0; i < 500; i++) {
            PetWalk walk = PetWalk.choose(startX, startY, width, height, 74, random);
            int x = startX + walk.dx;
            int y = startY + walk.dy;
            if (x < 0 || x > width || y < 0 || y > height)
                throw new AssertionError("Avatar walked outside its bounds");
            double bearing = Math.atan2(walk.dy, walk.dx);
            int octant = (int) Math.round(bearing / (Math.PI / 4));
            bearings |= 1 << Math.floorMod(octant, 8);
            if (x == 0) edges |= 1;
            if (x == width) edges |= 2;
            if (y == 0) edges |= 4;
            if (y == height) edges |= 8;
        }
        if (bearings != 255 || edges != 15)
            throw new AssertionError("Avatar roaming missed a direction or edge");
    }

    private static void checkNarrowBounds(Random random) {
        PetWalk vertical = PetWalk.choose(0, 60, 0, 240, 100, random);
        PetWalk horizontal = PetWalk.choose(70, 0, 280, 0, 100, random);
        PetWalk stationary = PetWalk.choose(0, 0, 0, 0, 100, random);
        if (vertical.dx != 0 || vertical.dy != 180 || horizontal.dx != 210 || horizontal.dy != 0
                || stationary.dx != 0 || stationary.dy != 0)
            throw new AssertionError("Avatar chose an invalid path for the available travel");
    }
}
