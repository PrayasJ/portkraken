/*
 * Even spacing: which refresh of the screen each picture of a game is shown at.
 *
 * A game that makes 34 pictures a second on a 120 Hz screen shows some for three refreshes and some
 * for four, which looks rougher than a steady 30. This picks the fastest rate that divides the
 * screen's and that the game holds, goes down when it can't, and tries the next one up now and then.
 * Where being even would cost more than a fifth of the speed, it leaves the speed.
 *
 * Times are in nanoseconds of CLOCK_MONOTONIC. Nothing here depends on Android, see pace_test.c.
 */
#pragma once
#include <stdbool.h>
#include <stdint.h>
#include <string.h>

#define PACE_SLOWEST 50000000LL /* never held to less than 20 a second */
#define PACE_WINDOW 45          /* pictures looked at before a decision */
#define PACE_HOLD 10000000000LL /* before the next rate up is tried, doubled each time that fails */
#define PACE_HOLD_MOST 160000000000LL

struct pace
{
    int64_t refresh; /* length of one refresh */
    int least;       /* the fewest refreshes a picture stays: 2 when a made-up one goes in between */
    int hold;        /* refreshes each picture stays */
    int64_t grid;    /* when some refresh happened */
    int64_t last;    /* what the last picture was planned for */
    int seen, late;
    int64_t slack;   /* summed */
    int64_t first_ready, last_ready;
    int64_t try_at, wait, raised_at;
    int64_t raised_slack; /* room there was at the last try */
};

static inline int pace_most( const struct pace *p )
{
    int most = (int)(PACE_SLOWEST / p->refresh);
    return most < p->least ? p->least : most;
}

static inline void pace_window( struct pace *p )
{
    p->seen = p->late = 0;
    p->slack = p->first_ready = p->last_ready = 0;
}

static inline void pace_start( struct pace *p, double hz, int least )
{
    memset( p, 0, sizeof(*p) );
    p->refresh = (int64_t)(1e9 / (hz < 20 ? 60 : hz));
    p->least = p->hold = least;
    p->wait = PACE_HOLD;
}

static inline int64_t pace_period( const struct pace *p ) { return p->refresh * p->hold; }

/* How long after a picture the made-up one is shown: on a refresh, so not always exactly halfway. */
static inline int64_t pace_between( const struct pace *p ) { return p->refresh * (p->hold / 2); }

/* A refresh was seen to happen at this time. */
static inline void pace_seen( struct pace *p, int64_t time ) { if (time > 0) p->grid = time; }

/* The time to ask for so that the picture is shown at the first refresh from [time] on: half a
 * refresh before it, where a little jitter does not move it to another one. */
static inline int64_t pace_align( const struct pace *p, int64_t time )
{
    int64_t past = (time - p->grid) % p->refresh;
    if (past < 0) past += p->refresh;
    return (past ? time + p->refresh - past : time) - p->refresh / 2;
}

/* What to ask for with the picture that arrives now. */
static inline int64_t pace_plan( struct pace *p, int64_t now )
{
    int64_t next = p->last + pace_period( p );
    if (!p->last || next < now - pace_period( p )) next = now; /* the first one, or after a pause */
    p->last = pace_align( p, next );
    return p->last;
}

/* The picture planned for [plan] was finished at [ready]. Returns whether the rate changed. */
static inline bool pace_ready( struct pace *p, int64_t plan, int64_t ready )
{
    int64_t period = pace_period( p ), mean;
    int before = p->hold;

    if (p->last_ready && ready - p->last_ready > 250000000LL) pace_window( p ); /* loading says nothing */
    if (!p->first_ready) { p->first_ready = p->last_ready = ready; return false; }
    if (ready > p->last_ready) p->last_ready = ready;
    p->seen++;
    if (ready > plan + p->refresh / 2) p->late++;
    p->slack += plan - ready;
    /* a try at a faster rate that fails is ended soon */
    if (p->seen < (p->raised_at && p->late * 2 > PACE_WINDOW / 3 ? PACE_WINDOW / 3 : PACE_WINDOW)) return false;

    mean = (p->last_ready - p->first_ready) / p->seen;
    if (p->late * 100 > p->seen * 12 && mean > period + period / 33)
    {
        while (p->hold < pace_most( p ) && pace_period( p ) < mean + mean / 50) p->hold++;
        /* 20 a second on a 60 Hz screen is no gain for a game that makes 27: better uneven, then */
        if (p->hold > before && pace_period( p ) > mean + mean / 5) p->hold--;
        if (p->raised_at && ready - p->raised_at < 10000000000LL && p->wait < PACE_HOLD_MOST) p->wait *= 2;
        p->raised_at = 0;
        p->try_at = ready + p->wait;
    }
    else if (p->late * 100 > p->seen * 3)
    {
        if (p->slack / p->seen < period) p->last += p->refresh; /* fast enough, only planned too early */
    }
    else if (p->hold > p->least && p->slack / p->seen > period / 2
             && (ready > p->try_at || (p->raised_slack && p->slack / p->seen > p->raised_slack + p->refresh / 2)))
    {
        p->raised_slack = p->slack / p->seen;
        p->hold--;
        p->raised_at = ready;
        p->try_at = ready + p->wait;
    }
    else if (p->raised_at && ready - p->raised_at > 30000000000LL)
    {
        p->raised_at = 0;
        p->wait = PACE_HOLD;
    }
    pace_window( p );
    return p->hold != before;
}
