/* A made-up game and screen for pace.h: cc -I../../main/cpp pace_test.c && ./a.out */
#include <stdio.h>
#include <stdlib.h>
#include "pace.h"
#define MS 1000000LL

static int failed;
static unsigned seed = 7;
static double wobble( double by ) { seed = seed * 1103515245u + 12345u; return ((seed >> 16) % 2001 / 1000.0 - 1) * by; }

/* Runs the game for [seconds]; it takes [ms] for a picture, has [images] to draw into, and gets one
 * back when the next is shown. Returns the share of pictures in the last half shown for the usual time. */
static double play( struct pace *p, int64_t *clock, double hz, double ms, double wob, int seconds, int images )
{
    int64_t v = (int64_t)(1e9 / hz), end = *clock + seconds * 1000 * MS, half = *clock + seconds * 500 * MS;
    int64_t shown[8] = { 0 }, done = *clock;
    int n = 0, good = 0, all = 0;
    while (done < end)
    {
        int64_t from = n >= images ? shown[(n - images + 1) & 7] : 0, start = done > from ? done : from;
        int64_t plan = pace_plan( p, start ), at;
        done = start + (int64_t)((ms + wobble( wob )) * MS);
        at = plan > done ? plan : done;
        at = (at + v - 1) / v * v; /* the screen's refreshes */
        if (n && at <= shown[(n - 1) & 7]) at = shown[(n - 1) & 7] + v;
        shown[n & 7] = at;
        if (n && start > half) { int64_t d = at - shown[(n - 1) & 7]; all++; if (llabs( d - pace_period( p ) ) < v / 2) good++; }
        pace_seen( p, at );
        pace_ready( p, plan, done );
        n++;
    }
    *clock = done;
    return all ? (double)good / all : 0;
}

static void check( const char *what, struct pace *p, double hz, double even, int want, double least )
{
    int rate = (int)(hz / p->hold + 0.5);
    bool ok = rate == want && even >= least;
    printf( "%s %s: %d a second, %.0f%% even\n", ok ? "ok  " : "FAIL", what, rate, even * 100 );
    if (!ok) failed = 1;
}

int main( void )
{
    struct pace p;
    int64_t t = 1000 * MS;
    double e;
    pace_start( &p, 120, 1 );
    e = play( &p, &t, 120, 29, 2, 40, 3 );
    check( "34 a second on 120 Hz", &p, 120, e, 30, .95 );
    e = play( &p, &t, 120, 22, 2, 30, 3 );
    check( "then lighter, 45 a second", &p, 120, e, 40, .8 );
    e = play( &p, &t, 120, 38, 2, 20, 3 );
    check( "then heavy, 26 a second", &p, 120, e, 24, .9 );
    pace_start( &p, 60, 1 );
    e = play( &p, &t, 60, 8, 1, 10, 3 );
    check( "fast game on 60 Hz", &p, 60, e, 60, .95 );
    pace_start( &p, 144, 2 );
    e = play( &p, &t, 144, 24, 2, 40, 3 );
    check( "room for a picture between, 144 Hz", &p, 144, e, 36, .95 );
    pace_start( &p, 60, 2 );
    e = play( &p, &t, 60, 29, 2, 40, 3 );
    check( "room for a picture between, 60 Hz", &p, 60, e, 30, .95 );
    pace_start( &p, 120, 2 );
    e = play( &p, &t, 120, 39, 2, 40, 3 );
    check( "room for a picture between, 120 Hz", &p, 120, e, 24, .95 );
    pace_start( &p, 60, 2 );
    e = play( &p, &t, 60, 37, 2, 40, 3 );
    check( "27 a second on 60 Hz stays fast", &p, 60, e, 30, 0 );
    return failed;
}
