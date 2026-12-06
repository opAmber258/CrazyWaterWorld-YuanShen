package com.opamb.barotrauma.world.level;

/** 战役地图与连接关预设共用的原作同步随机数。基准为 1.15.33.2。 */
public final class CampaignRandom {
    private final int[] state = new int[624];
    private int index = state.length;

    public CampaignRandom(String seed) {
        state[0] = Math.abs(seedHash(seed));
        for (int i = 1; i < state.length; i++) {
            int previous = state[i - 1];
            state[i] = 1812433253 * (previous ^ (previous >>> 30)) + i;
        }
    }

    public static int seedHash(String seed) {
        int first = 352654597;
        int second = first;
        for (int i = 0; i < seed.length(); i += 2) {
            first = first * 33 ^ seed.charAt(i);
            if (i + 1 < seed.length()) {
                second = second * 33 ^ seed.charAt(i + 1);
            }
        }
        return first + second * 1566083941;
    }

    public double nextDouble() {
        return nextNonnegative() * 0x1.0p-31;
    }

    public int nextInt() {
        int value = nextNonnegative();
        return value == Integer.MAX_VALUE ? nextNonnegative() : value;
    }

    private int nextNonnegative() {
        if (index == state.length) {
            for (int i = 0; i < state.length; i++) {
                int bits = (state[i] & 0x80000000) | (state[(i + 1) % 624] & 0x7fffffff);
                state[i] = state[(i + 397) % 624] ^ (bits >>> 1) ^ ((bits & 1) * 0x9908b0df);
            }
            index = 0;
        }
        int value = state[index++];
        value ^= value >>> 11;
        value ^= (value << 7) & 0x9d2c5680;
        value ^= (value << 15) & 0xefc60000;
        value ^= value >>> 18;
        return value & 0x7fffffff;
    }
}
