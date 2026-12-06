package com.opamb.barotrauma.campaign;

/** Stock respawn manager timing, expressed in server ticks. */
final class CampaignDeathTiming {
    static final int TICKS_PER_SECOND = 20;
    static final int MIN_ROUND_AGE = 60 * TICKS_PER_SECOND;
    static final int SOLO_WIPE_DELAY = 5 * TICKS_PER_SECOND;
    static final int NO_RESPAWN_WIPE_DELAY = 120 * TICKS_PER_SECOND;

    private long respawnAt = -1;
    private long wipedAt = -1;

    boolean updateWipe(long now, boolean anyCrew, boolean ableToAct, boolean multiplayer) {
        if (!anyCrew || ableToAct) {
            wipedAt = -1;
            return false;
        }
        if (wipedAt < 0) wipedAt = now;
        return now - wipedAt >= (multiplayer ? NO_RESPAWN_WIPE_DELAY : SOLO_WIPE_DELAY);
    }

    void updateQueue(long now, long roundStarted, int eligibleCrew, int queued,
                     double minimumRatio, int intervalSeconds) {
        int minimum = Math.max((int) (eligibleCrew * minimumRatio), 1);
        if (queued == 0 || now - roundStarted < MIN_ROUND_AGE) {
            respawnAt = -1;
        } else if (respawnAt < 0 && queued >= minimum) {
            respawnAt = now + (long) intervalSeconds * TICKS_PER_SECOND;
        }
    }

    boolean ready(long now) {
        return respawnAt >= 0 && now >= respawnAt;
    }

    int secondsLeft(long now) {
        return respawnAt < 0 ? -1 : (int) Math.max(0, (respawnAt - now + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
    }

    void finishDispatch() {
        respawnAt = -1;
    }
}
