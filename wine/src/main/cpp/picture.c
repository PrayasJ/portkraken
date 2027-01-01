/*
 * What happens to a game's finished pictures on their way to the screen.
 *
 * The engine's wineandroid.so gives each picture to Android's compositor as it is. It looks up the
 * functions for that with dlsym() when it is loaded; hook() has it find the ones here instead, so
 * the engine itself stays as it was downloaded. Depending on configure():
 *  - sharp:    a picture smaller than the screen is enlarged with Snapdragon Game Super Resolution,
 *              instead of being stretched by the compositor;
 *  - steady:   pictures are shown evenly spaced, see pace.h;
 *  - generate: between every two pictures goes one made by the graphics driver from the two before
 *              it (GL_QCOM_frame_extrapolation), where the driver can.
 * With all off, or when anything here fails, a picture goes on as it came.
 */
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl32.h>
#include <GLES2/gl2ext.h>
#include <android/hardware_buffer.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/rect.h>
#include <android/sync.h>
#include <dlfcn.h>
#include <elf.h>
#include <jni.h>
#include <link.h>
#include <poll.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <time.h>
#include <unistd.h>

#include "pace.h"
#include "sgsr1.h"

/* android/surface_control.h, which is only for C++ here and for Android 10 and later */
typedef struct ASurfaceControl ASurfaceControl;
typedef struct ASurfaceTransaction ASurfaceTransaction;
typedef struct ASurfaceTransactionStats ASurfaceTransactionStats;
typedef void (*OnComplete)( void *context, ASurfaceTransactionStats *stats );

#define LOG( ... ) __android_log_print( ANDROID_LOG_INFO, "picture", __VA_ARGS__ )
#define SLOTS 7
#define INPUTS 12

/* Android's own functions; ours have the same shape. */
#define CALLS( X ) \
    X( ASurfaceControl *, ASurfaceControl_createFromWindow, (ANativeWindow *window, const char *name) ) \
    X( void, ASurfaceTransaction_apply, (ASurfaceTransaction *transaction) ) \
    X( void, ASurfaceTransaction_reparent, (ASurfaceTransaction *transaction, ASurfaceControl *control, ASurfaceControl *parent) ) \
    X( void, ASurfaceTransaction_setBuffer, (ASurfaceTransaction *transaction, ASurfaceControl *control, AHardwareBuffer *buffer, int fence) ) \
    X( void, ASurfaceTransaction_setGeometry, (ASurfaceTransaction *transaction, ASurfaceControl *control, const ARect *source, const ARect *destination, int32_t transform) ) \
    X( void, ASurfaceTransaction_setOnComplete, (ASurfaceTransaction *transaction, void *context, OnComplete function) )

#define DECLARE( ret, name, args ) static ret (*real_##name) args; static ret my_##name args;
CALLS( DECLARE )

/* Only called. */
static ASurfaceTransaction *(*p_create)( void );
static void (*p_delete)( ASurfaceTransaction * );
static void (*p_acquire)( ASurfaceControl * );
static void (*p_release)( ASurfaceControl * );
static void (*p_set_time)( ASurfaceTransaction *, int64_t );
static int (*p_previous_release)( ASurfaceTransactionStats *, ASurfaceControl * );
static int (*p_present_fence)( ASurfaceTransactionStats * );

static atomic_bool sharp, steady, generate;
static atomic_int screen_width, screen_height;
static _Atomic float screen_hz;
static atomic_int limit;  /* the most pictures a second, 0 for no such limit */
static atomic_int made, held;  /* for the session: pictures made up so far, and the steady rate */

/* One of our own pictures. */
struct slot
{
    AHardwareBuffer *buffer;
    EGLImageKHR      image;
    GLuint           texture, frame;
    int              fence; /* of the screen letting go of it */
    bool             busy;
};

/* A game's picture as a texture. */
struct input
{
    AHardwareBuffer *buffer;
    EGLImageKHR      image;
    GLuint           texture, frame;
    unsigned         used;
};

/* The engine's layer for one window. Its lock is held from setBuffer to apply. */
struct layer
{
    struct layer    *next;
    ASurfaceControl *control;
    int              refs;
    pthread_mutex_t  lock;
    bool             gone;
    int              width, height;          /* of the game's pictures */
    unsigned         format;                 /* the same for ours, 8 or 10 bits a colour */
    int              out_width, out_height;  /* of ours */
    struct slot      slots[SLOTS];
    struct input     inputs[INPUTS];
    unsigned         count;
    int              round;                  /* goes up when the slots are made anew */
    int              shown;                  /* the slot given to the compositor last, -1 for the game's own */
    GLuint           past[2], past_frame[2], middle, middle_frame;
    int              kept;                   /* pictures in past, the newest at [turn] */
    int              turn;
    struct pace      pace;
    float            pace_hz;
    int              pace_least;
    int              shown_fence;            /* signals when the last picture seen to complete was shown */
};

/* What one transaction needs when it completes. */
struct done
{
    struct layer *layer;
    int           replaced, round;
    int64_t       plan;   /* 0 for a made-up picture */
    int           ready;  /* fence of the picture */
    void         *context;
    OnComplete function;
};

/* Between setBuffer and apply, which the engine calls one after the other on one thread. */
static __thread struct
{
    ASurfaceTransaction *transaction;
    struct layer        *layer;
    int                  replaced, slot, extra, extra_fence, ready;
    int64_t              plan;
    ARect                destination;
} now_doing;

static pthread_mutex_t layers_lock = PTHREAD_MUTEX_INITIALIZER;
static struct layer *layers;

/* The graphics side: one context, used by one thread at a time. */
static pthread_mutex_t gl_lock = PTHREAD_MUTEX_INITIALIZER;
static EGLDisplay display;
static EGLContext context;
static int gl_state; /* 0 not tried, 1 there, -1 failed */
static GLuint program, vertices;
static GLint viewport_info;
static PFNEGLGETNATIVECLIENTBUFFERANDROIDPROC get_client_buffer;
static PFNEGLCREATEIMAGEKHRPROC create_image;
static PFNEGLDESTROYIMAGEKHRPROC destroy_image;
static PFNEGLCREATESYNCKHRPROC create_sync;
static PFNEGLDESTROYSYNCKHRPROC destroy_sync;
static PFNEGLWAITSYNCKHRPROC wait_sync;
static PFNEGLDUPNATIVEFENCEFDANDROIDPROC dup_fence;
static PFNGLEGLIMAGETARGETTEXTURE2DOESPROC image_texture;
static void (*extrapolate)( GLuint, GLuint, GLuint, GLfloat );

static int64_t now( void )
{
    struct timespec t;
    clock_gettime( CLOCK_MONOTONIC, &t );
    return t.tv_sec * 1000000000LL + t.tv_nsec;
}

/* When a fence signalled, 0 when it hasn't or can't be told. */
static int64_t signalled( int fence )
{
    struct sync_file_info *info;
    int64_t at = 0;

    if (fence < 0 || !(info = sync_file_info( fence ))) return 0;
    if (info->status == 1)
    {
        struct sync_fence_info *fences = sync_get_fence_info( info );
        for (unsigned i = 0; i < info->num_fences; i++) if ((int64_t)fences[i].timestamp_ns > at) at = fences[i].timestamp_ns;
    }
    sync_file_info_free( info );
    return at;
}

/* Graphics */

static GLuint shader( GLenum kind, const char *text )
{
    GLuint id = glCreateShader( kind );
    GLint ok = 0;
    glShaderSource( id, 1, &text, NULL );
    glCompileShader( id );
    glGetShaderiv( id, GL_COMPILE_STATUS, &ok );
    if (!ok)
    {
        char log[400] = "";
        glGetShaderInfoLog( id, sizeof(log), NULL, log );
        LOG( "shader: %s", log );
    }
    return id;
}

static bool gl_start( void )
{
    static const char corners[] =
        "#version 310 es\nlayout(location=0) out highp vec4 uv;"
        "void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);uv=vec4(p,0,0);gl_Position=vec4(p*2.0-1.0,0,1);}";
    EGLint config_wants[] = { EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_NONE }, count = 0;
    EGLint wants[] = { EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE, 0, EGL_NONE };
    const char *has;
    EGLConfig config;
    GLint ok = 0;

    display = eglGetDisplay( EGL_DEFAULT_DISPLAY );
    if (!eglInitialize( display, NULL, NULL ) || !eglChooseConfig( display, config_wants, &config, 1, &count ) || !count) return false;
    has = eglQueryString( display, EGL_EXTENSIONS );
    if (!has || !strstr( has, "EGL_KHR_surfaceless_context" ) || !strstr( has, "EGL_ANDROID_native_fence_sync" )
        || !strstr( has, "EGL_ANDROID_get_native_client_buffer" )) return false;
    /* before the game's own drawing, or a picture would wait for the next one to be drawn */
    if (strstr( has, "EGL_IMG_context_priority" )) { wants[2] = EGL_CONTEXT_PRIORITY_LEVEL_IMG; wants[3] = EGL_CONTEXT_PRIORITY_HIGH_IMG; }
    if ((context = eglCreateContext( display, config, EGL_NO_CONTEXT, wants )) == EGL_NO_CONTEXT) return false;
    if (!eglMakeCurrent( display, EGL_NO_SURFACE, EGL_NO_SURFACE, context )) return false;
#define FIND( var, name ) if (!(var = (void *)eglGetProcAddress( name ))) return false
    FIND( get_client_buffer, "eglGetNativeClientBufferANDROID" );
    FIND( create_image, "eglCreateImageKHR" );
    FIND( destroy_image, "eglDestroyImageKHR" );
    FIND( create_sync, "eglCreateSyncKHR" );
    FIND( destroy_sync, "eglDestroySyncKHR" );
    FIND( wait_sync, "eglWaitSyncKHR" );
    FIND( dup_fence, "eglDupNativeFenceFDANDROID" );
    FIND( image_texture, "glEGLImageTargetTexture2DOES" );
#undef FIND
    has = (const char *)glGetString( GL_EXTENSIONS );
    if (has && strstr( has, "GL_QCOM_frame_extrapolation" )) extrapolate = (void *)eglGetProcAddress( "glExtrapolateTex2DQCOM" );
    program = glCreateProgram();
    glAttachShader( program, shader( GL_VERTEX_SHADER, corners ) );
    glAttachShader( program, shader( GL_FRAGMENT_SHADER, sgsr1 ) );
    glLinkProgram( program );
    glGetProgramiv( program, GL_LINK_STATUS, &ok );
    if (!ok) return false;
    viewport_info = glGetUniformLocation( program, "ViewportInfo[0]" );
    glGenVertexArrays( 1, &vertices );
    LOG( "%s, %s, made-up pictures: %s", glGetString( GL_RENDERER ), glGetString( GL_VERSION ), extrapolate ? "yes" : "no" );
    return true;
}

/* Takes the context for this thread; false when there is none. */
static bool gl_begin( void )
{
    pthread_mutex_lock( &gl_lock );
    if (!gl_state)
    {
        gl_state = gl_start() ? 1 : -1;
        if (gl_state < 0) LOG( "no graphics for pictures: %#x", eglGetError() );
        eglMakeCurrent( display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT );
    }
    if (gl_state > 0 && eglMakeCurrent( display, EGL_NO_SURFACE, EGL_NO_SURFACE, context )) return true;
    pthread_mutex_unlock( &gl_lock );
    return false;
}

static void gl_end( void )
{
    eglMakeCurrent( display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT );
    pthread_mutex_unlock( &gl_lock );
}

/* Has what is drawn from here on wait for the fence, which is taken. */
static void gl_wait( int fence )
{
    EGLint about[] = { EGL_SYNC_NATIVE_FENCE_FD_ANDROID, fence, EGL_NONE };
    EGLSyncKHR sync;

    if (fence < 0) return;
    if ((sync = create_sync( display, EGL_SYNC_NATIVE_FENCE_ANDROID, about )) == EGL_NO_SYNC_KHR)
    {
        struct pollfd wait = { .fd = fence, .events = POLLIN };
        poll( &wait, 1, 100 );
        close( fence );
        return;
    }
    wait_sync( display, sync, 0 );
    destroy_sync( display, sync );
}

/* A fence for everything drawn so far, -1 (and waited for) when there is none to be had. */
static int gl_fence( void )
{
    EGLSyncKHR sync = create_sync( display, EGL_SYNC_NATIVE_FENCE_ANDROID, NULL );
    int fence = -1;

    glFlush();
    if (sync != EGL_NO_SYNC_KHR)
    {
        fence = dup_fence( display, sync );
        destroy_sync( display, sync );
    }
    if (fence < 0) glFinish();
    return fence;
}

static void smooth( void )
{
    glTexParameteri( GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR );
    glTexParameteri( GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR );
    glTexParameteri( GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE );
    glTexParameteri( GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE );
}

static bool frame_for( GLuint texture, GLuint *frame )
{
    glGenFramebuffers( 1, frame );
    glBindFramebuffer( GL_FRAMEBUFFER, *frame );
    glFramebufferTexture2D( GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0 );
    return glCheckFramebufferStatus( GL_FRAMEBUFFER ) == GL_FRAMEBUFFER_COMPLETE;
}

static bool wrap( AHardwareBuffer *buffer, EGLImageKHR *image, GLuint *texture, GLuint *frame )
{
    EGLint keep[] = { EGL_IMAGE_PRESERVED_KHR, EGL_TRUE, EGL_NONE };

    *image = create_image( display, EGL_NO_CONTEXT, EGL_NATIVE_BUFFER_ANDROID, get_client_buffer( buffer ), keep );
    if (*image == EGL_NO_IMAGE_KHR) return false;
    glGenTextures( 1, texture );
    glBindTexture( GL_TEXTURE_2D, *texture );
    image_texture( GL_TEXTURE_2D, *image );
    smooth();
    return frame_for( *texture, frame );
}

static void unwrap( AHardwareBuffer **buffer, EGLImageKHR *image, GLuint *texture, GLuint *frame )
{
    if (*frame) glDeleteFramebuffers( 1, frame );
    if (*texture) glDeleteTextures( 1, texture );
    if (*image) destroy_image( display, *image );
    if (*buffer) AHardwareBuffer_release( *buffer );
    *frame = *texture = 0;
    *image = EGL_NO_IMAGE_KHR;
    *buffer = NULL;
}

static void drop_past( struct layer *layer )
{
    glDeleteFramebuffers( 2, layer->past_frame );
    glDeleteTextures( 2, layer->past );
    glDeleteFramebuffers( 1, &layer->middle_frame );
    glDeleteTextures( 1, &layer->middle );
    memset( layer->past, 0, sizeof(layer->past) );
    memset( layer->past_frame, 0, sizeof(layer->past_frame) );
    layer->middle = layer->middle_frame = 0;
    layer->kept = 0;
}

/* The compositor keeps what it still shows alive by itself. */
static void drop_slots( struct layer *layer )
{
    for (int i = 0; i < SLOTS; i++)
    {
        struct slot *slot = &layer->slots[i];
        if (slot->fence >= 0) close( slot->fence );
        slot->fence = -1;
        slot->busy = false;
        unwrap( &slot->buffer, &slot->image, &slot->texture, &slot->frame );
    }
    layer->shown = -1;
    layer->round++;
}

static void drop_inputs( struct layer *layer )
{
    for (int i = 0; i < INPUTS; i++)
    {
        struct input *in = &layer->inputs[i];
        unwrap( &in->buffer, &in->image, &in->texture, &in->frame );
    }
}

static struct input *input_for( struct layer *layer, AHardwareBuffer *buffer )
{
    struct input *in = layer->inputs;

    for (int i = 0; i < INPUTS; i++)
    {
        if (layer->inputs[i].buffer == buffer) { in = &layer->inputs[i]; in->used = layer->count; return in; }
        if (layer->inputs[i].used < in->used) in = &layer->inputs[i];
    }
    unwrap( &in->buffer, &in->image, &in->texture, &in->frame );
    AHardwareBuffer_acquire( in->buffer = buffer );
    in->used = layer->count;
    if (wrap( buffer, &in->image, &in->texture, &in->frame )) return in;
    unwrap( &in->buffer, &in->image, &in->texture, &in->frame );
    in->used = 0;
    return NULL;
}

/* A picture of ours that nobody looks at, -1 when all are in use. */
static int free_slot( struct layer *layer )
{
    int i;
    for (i = 0; i < SLOTS && layer->slots[i].busy; i++) {}
    if (i == SLOTS) return -1;
    struct slot *slot = &layer->slots[i];
    if (!slot->buffer)
    {
        AHardwareBuffer_Desc desc = {
            .width = layer->out_width, .height = layer->out_height, .layers = 1, .format = layer->format,
            .usage = AHARDWAREBUFFER_USAGE_GPU_FRAMEBUFFER | AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE | AHARDWAREBUFFER_USAGE_COMPOSER_OVERLAY,
        };
        if (AHardwareBuffer_allocate( &desc, &slot->buffer )) { slot->buffer = NULL; return -1; }
        if (!wrap( slot->buffer, &slot->image, &slot->texture, &slot->frame ))
        {
            unwrap( &slot->buffer, &slot->image, &slot->texture, &slot->frame );
            return -1;
        }
    }
    gl_wait( slot->fence );
    slot->fence = -1;
    return i;
}

/* Draws a picture of the game's size into one of ours. */
static void draw( struct layer *layer, GLuint texture, GLuint frame, struct slot *slot )
{
    GLenum all = GL_COLOR_ATTACHMENT0;

    if (layer->out_width == layer->width && layer->out_height == layer->height)
    {
        glBindFramebuffer( GL_READ_FRAMEBUFFER, frame );
        glBindFramebuffer( GL_DRAW_FRAMEBUFFER, slot->frame );
        glBlitFramebuffer( 0, 0, layer->width, layer->height, 0, 0, layer->width, layer->height, GL_COLOR_BUFFER_BIT, GL_NEAREST );
        return;
    }
    glBindFramebuffer( GL_FRAMEBUFFER, slot->frame );
    glInvalidateFramebuffer( GL_FRAMEBUFFER, 1, &all );
    glViewport( 0, 0, layer->out_width, layer->out_height );
    glUseProgram( program );
    glUniform4f( viewport_info, 1.0f / layer->width, 1.0f / layer->height, layer->width, layer->height );
    glBindVertexArray( vertices );
    glBindTexture( GL_TEXTURE_2D, texture );
    glDrawArrays( GL_TRIANGLES, 0, 3 );
}

static GLuint plain_texture( int width, int height, GLuint *frame )
{
    GLuint texture;
    glGenTextures( 1, &texture );
    glBindTexture( GL_TEXTURE_2D, texture );
    glTexStorage2D( GL_TEXTURE_2D, 1, GL_RGBA8, width, height );
    smooth();
    frame_for( texture, frame );
    return texture;
}

/* Keeps this picture, and makes one for [when], a part of the way to the next. False when there is nothing to make it from. */
static bool make_middle( struct layer *layer, struct input *in, float when )
{
    int width = layer->width, height = layer->height;

    if (!layer->middle)
    {
        for (int i = 0; i < 2; i++) layer->past[i] = plain_texture( width, height, &layer->past_frame[i] );
        layer->middle = plain_texture( width, height, &layer->middle_frame );
        layer->kept = 0;
    }
    layer->turn ^= 1;
    glBindFramebuffer( GL_READ_FRAMEBUFFER, in->frame );
    glBindFramebuffer( GL_DRAW_FRAMEBUFFER, layer->past_frame[layer->turn] );
    glBlitFramebuffer( 0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST );
    if (layer->kept < 2) layer->kept++;
    if (layer->kept < 2) return false;
    extrapolate( layer->past[layer->turn ^ 1], layer->past[layer->turn], layer->middle, when );
    return glGetError() == GL_NO_ERROR;
}

/* Layers */

static struct layer *find_layer( ASurfaceControl *control )
{
    struct layer *layer;
    pthread_mutex_lock( &layers_lock );
    for (layer = layers; layer && layer->control != control; layer = layer->next) {}
    if (layer) layer->refs++;
    pthread_mutex_unlock( &layers_lock );
    return layer;
}

static void put_layer( struct layer *layer )
{
    bool last;
    pthread_mutex_lock( &layers_lock );
    last = !--layer->refs;
    pthread_mutex_unlock( &layers_lock );
    if (!last) return;
    if (gl_begin())
    {
        drop_past( layer );
        drop_slots( layer );
        drop_inputs( layer );
        gl_end();
    }
    if (layer->shown_fence >= 0) close( layer->shown_fence );
    p_release( layer->control );
    pthread_mutex_destroy( &layer->lock );
    free( layer );
}

static ASurfaceControl *my_ASurfaceControl_createFromWindow( ANativeWindow *window, const char *name )
{
    ASurfaceControl *control = real_ASurfaceControl_createFromWindow( window, name );
    struct layer *layer;

    if (!control || !(layer = calloc( 1, sizeof(*layer) ))) return control;
    p_acquire( layer->control = control );
    layer->refs = 1;
    layer->shown = layer->shown_fence = -1;
    for (int i = 0; i < SLOTS; i++) layer->slots[i].fence = -1;
    pthread_mutex_init( &layer->lock, NULL );
    pthread_mutex_lock( &layers_lock );
    layer->next = layers;
    layers = layer;
    pthread_mutex_unlock( &layers_lock );
    return control;
}

/* The engine takes a layer off the screen this way, for good. */
static void my_ASurfaceTransaction_reparent( ASurfaceTransaction *transaction, ASurfaceControl *control, ASurfaceControl *parent )
{
    struct layer **at, *layer = NULL;

    real_ASurfaceTransaction_reparent( transaction, control, parent );
    if (parent) return;
    pthread_mutex_lock( &layers_lock );
    for (at = &layers; *at && (*at)->control != control; at = &(*at)->next) {}
    if ((layer = *at)) *at = layer->next;
    pthread_mutex_unlock( &layers_lock );
    if (!layer) return;
    pthread_mutex_lock( &layer->lock );
    layer->gone = true;
    pthread_mutex_unlock( &layer->lock );
    put_layer( layer );
}

/* How big ours should be: as big as it gets on the screen, but at most twice as big each way. */
static void choose_size( struct layer *layer )
{
    float wide = screen_width, high = screen_height, by;

    layer->out_width = layer->width;
    layer->out_height = layer->height;
    if (!sharp || wide <= 0 || high <= 0) return;
    by = wide / layer->width < high / layer->height ? wide / layer->width : high / layer->height;
    if (by < 1.1f) return;
    if (by > 2) by = 2;
    layer->out_width = (int)(layer->width * by + 0.5f) & ~1;
    layer->out_height = (int)(layer->height * by + 0.5f) & ~1;
}

static void completed( void *context, ASurfaceTransactionStats *stats )
{
    struct done *done = context;
    struct layer *layer = done->layer;
    int64_t ready = signalled( done->ready );
    int shown = p_present_fence ? p_present_fence( stats ) : -1;

    pthread_mutex_lock( &layer->lock );
    if (done->replaced >= 0 && done->round == layer->round)
    {
        struct slot *slot = &layer->slots[done->replaced];
        if (slot->fence >= 0) close( slot->fence );
        slot->fence = p_previous_release( stats, layer->control );
        slot->busy = false;
    }
    pace_seen( &layer->pace, signalled( layer->shown_fence ) );
    if (layer->shown_fence >= 0) close( layer->shown_fence );
    layer->shown_fence = shown;
    if (done->plan && ready && layer->pace.refresh && pace_ready( &layer->pace, done->plan, ready ))
    {
        held = (int)(1e9 / pace_period( &layer->pace ) + 0.5);
        LOG( "steady: %d a second", held );
    }
    pthread_mutex_unlock( &layer->lock );
    if (done->ready >= 0) close( done->ready );
    if (done->function) done->function( done->context, stats );
    put_layer( layer );
    free( done );
}

static void on_complete( ASurfaceTransaction *transaction, struct layer *layer, int replaced, int64_t plan, int ready,
                         void *context, OnComplete function )
{
    struct done *done = malloc( sizeof(*done) );

    if (!done) abort();
    *done = (struct done){ layer, replaced, layer->round, plan, ready, context, function };
    pthread_mutex_lock( &layers_lock );
    layer->refs++;
    pthread_mutex_unlock( &layers_lock );
    real_ASurfaceTransaction_setOnComplete( transaction, done, completed );
}

static void my_ASurfaceTransaction_setBuffer( ASurfaceTransaction *transaction, ASurfaceControl *control, AHardwareBuffer *buffer, int fence )
{
    struct layer *layer = find_layer( control );
    AHardwareBuffer_Desc desc;
    bool middle, enlarge, even;

    memset( &now_doing, 0, sizeof(now_doing) );
    now_doing.slot = now_doing.extra = now_doing.extra_fence = now_doing.ready = now_doing.replaced = -1;
    if (!layer)
    {
        real_ASurfaceTransaction_setBuffer( transaction, control, buffer, fence );
        return;
    }
    pthread_mutex_lock( &layer->lock );
    now_doing.transaction = transaction;
    now_doing.layer = layer;
    now_doing.replaced = layer->shown;
    layer->count++;

    AHardwareBuffer_describe( buffer, &desc );
    middle = generate && !(gl_state > 0 && !extrapolate);
    even = (steady || middle || limit > 0) && screen_hz > 0 && p_set_time;
    if (even)
    {
        int least = middle ? 2 : 1, most = limit;
        /* the fewest refreshes that keep under the limit */
        if (most > 0 && (int)(screen_hz / most + 0.99) > least) least = (int)(screen_hz / most + 0.99);
        if (layer->pace_hz != screen_hz || layer->pace_least != least)
        {
            pace_start( &layer->pace, screen_hz, least );
            LOG( "steady on %.0f Hz", (double)screen_hz );
        }
        layer->pace_hz = screen_hz;
        layer->pace_least = least;
        now_doing.plan = pace_plan( &layer->pace, now() );
        p_set_time( transaction, now_doing.plan );
    }
    else
    {
        layer->pace.refresh = 0;
        layer->pace_hz = 0;
        held = 0;
    }

    enlarge = desc.format == AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM || desc.format == AHARDWAREBUFFER_FORMAT_R8G8B8X8_UNORM
              || desc.format == AHARDWAREBUFFER_FORMAT_R10G10B10A2_UNORM;
    if (!enlarge && layer->count == 1) LOG( "pictures in format %u stay as they are", desc.format );
    if (enlarge && (sharp || middle) && gl_begin())
    {
        int width = layer->out_width, height = layer->out_height;
        unsigned format = layer->format;
        struct input *in;

        while (glGetError()) {}
        if (layer->width != (int)desc.width || layer->height != (int)desc.height)
        {
            layer->width = desc.width;
            layer->height = desc.height;
            drop_past( layer );
            drop_inputs( layer );
        }
        choose_size( layer );
        layer->format = desc.format;
        if (width != layer->out_width || height != layer->out_height || format != layer->format)
        {
            drop_slots( layer );
            now_doing.replaced = -1;
            LOG( "pictures of %dx%d (format %u) shown as %dx%d", layer->width, layer->height, layer->format, layer->out_width, layer->out_height );
        }
        middle = middle && extrapolate && even;
        if (!middle && layer->middle) drop_past( layer );
        /* at the screen's own size there is only something to do for the picture between */
        if ((middle || layer->out_width != layer->width) && (in = input_for( layer, buffer )))
        {
            int slot;
            gl_wait( fence >= 0 ? dup( fence ) : -1 );
            if ((slot = free_slot( layer )) >= 0)
            {
                draw( layer, in->texture, in->frame, &layer->slots[slot] );
                if (glGetError() == GL_NO_ERROR)
                {
                    layer->slots[slot].busy = true;
                    now_doing.slot = slot;
                    if (fence >= 0) close( fence );
                    fence = gl_fence();
                    buffer = layer->slots[slot].buffer;
                    if (middle && make_middle( layer, in, (float)pace_between( &layer->pace ) / pace_period( &layer->pace ) ) && (slot = free_slot( layer )) >= 0)
                    {
                        draw( layer, layer->middle, layer->middle_frame, &layer->slots[slot] );
                        layer->slots[slot].busy = true;
                        now_doing.extra = slot;
                        now_doing.extra_fence = gl_fence();
                    }
                }
            }
        }
        gl_end();
    }
    now_doing.ready = fence >= 0 ? dup( fence ) : -1;
    real_ASurfaceTransaction_setBuffer( transaction, control, buffer, fence );
}

static void my_ASurfaceTransaction_setGeometry( ASurfaceTransaction *transaction, ASurfaceControl *control, const ARect *source,
                                                const ARect *destination, int32_t transform )
{
    ARect ours = *source;

    if (now_doing.transaction == transaction && now_doing.layer)
    {
        now_doing.destination = *destination;
        if (now_doing.slot >= 0) ours = (ARect){ 0, 0, now_doing.layer->out_width, now_doing.layer->out_height };
    }
    real_ASurfaceTransaction_setGeometry( transaction, control, &ours, destination, transform );
}

static void my_ASurfaceTransaction_setOnComplete( ASurfaceTransaction *transaction, void *context, OnComplete function )
{
    if (now_doing.transaction != transaction || !now_doing.layer)
    {
        real_ASurfaceTransaction_setOnComplete( transaction, context, function );
        return;
    }
    on_complete( transaction, now_doing.layer, now_doing.replaced, now_doing.plan, now_doing.ready, context, function );
    now_doing.ready = -1;
}

static void my_ASurfaceTransaction_apply( ASurfaceTransaction *transaction )
{
    struct layer *layer = now_doing.layer;
    ASurfaceTransaction *second;

    real_ASurfaceTransaction_apply( transaction );
    if (now_doing.transaction != transaction || !layer) return;
    layer->shown = now_doing.slot;
    if (now_doing.extra >= 0 && !layer->gone && (second = p_create()))
    {
        ARect ours = { 0, 0, layer->out_width, layer->out_height };
        real_ASurfaceTransaction_setBuffer( second, layer->control, layer->slots[now_doing.extra].buffer, now_doing.extra_fence );
        real_ASurfaceTransaction_setGeometry( second, layer->control, &ours, &now_doing.destination, 0 /* as it is */ );
        p_set_time( second, now_doing.plan + pace_between( &layer->pace ) );
        on_complete( second, layer, layer->shown, 0, -1, NULL, NULL );
        real_ASurfaceTransaction_apply( second );
        p_delete( second );
        layer->shown = now_doing.extra;
        made++;
    }
    else if (now_doing.extra >= 0)
    {
        layer->slots[now_doing.extra].busy = false;
        layer->slots[now_doing.extra].fence = now_doing.extra_fence;
    }
    if (now_doing.ready >= 0) close( now_doing.ready );
    now_doing.transaction = NULL;
    now_doing.layer = NULL;
    pthread_mutex_unlock( &layer->lock );
    put_layer( layer );
}

/* Getting in between */

static void *my_dlsym( void *handle, const char *name )
{
    void *found = dlsym( handle, name );
#define SWAP( ret, call, args ) if (found && !strcmp( name, #call )) { real_##call = found; return my_##call; }
    CALLS( SWAP )
    return found;
}

struct search { const char *name; bool found; };

/* Points the library's entry for dlsym at ours. */
static int swap_dlsym( struct dl_phdr_info *info, size_t size, void *data )
{
    struct search *search = data;
    const char *file = info->dlpi_name ? strrchr( info->dlpi_name, '/' ) : NULL, *strings = NULL;
    const ElfW(Dyn) *dyn = NULL;
    const ElfW(Sym) *symbols = NULL;
    const ElfW(Rela) *jumps = NULL;
    size_t bytes = 0;

    if (strcmp( file ? file + 1 : info->dlpi_name ? info->dlpi_name : "", search->name )) return 0;
    for (int i = 0; i < info->dlpi_phnum; i++)
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) dyn = (void *)(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
    for (; dyn && dyn->d_tag != DT_NULL; dyn++)
    {
        void *at = (void *)(info->dlpi_addr + dyn->d_un.d_ptr);
        if (dyn->d_tag == DT_STRTAB) strings = at;
        else if (dyn->d_tag == DT_SYMTAB) symbols = at;
        else if (dyn->d_tag == DT_JMPREL) jumps = at;
        else if (dyn->d_tag == DT_PLTRELSZ) bytes = dyn->d_un.d_val;
    }
    if (!strings || !symbols || !jumps) return 1;
    for (size_t i = 0; i < bytes / sizeof(*jumps); i++)
    {
        if (strcmp( strings + symbols[ELF64_R_SYM( jumps[i].r_info )].st_name, "dlsym" )) continue;
        void **entry = (void **)(info->dlpi_addr + jumps[i].r_offset);
        uintptr_t page = sysconf( _SC_PAGESIZE ), start = (uintptr_t)entry & -page;
        /* read-only since it was filled in, and again afterwards */
        if (mprotect( (void *)start, page, PROT_READ | PROT_WRITE )) return 1;
        *entry = (void *)my_dlsym;
        mprotect( (void *)start, page, PROT_READ );
        search->found = true;
    }
    return 1;
}

/* To be called when the engine's library can be found, and before it is loaded for good. */
JNIEXPORT jboolean JNICALL Java_app_amphora_sdk_internal_driver_PictureFilter_hook( JNIEnv *env, jobject self, jstring path )
{
    const char *file = (*env)->GetStringUTFChars( env, path, NULL ), *name;
    struct search search = { 0 };
    void *android = dlopen( "libandroid.so", RTLD_NOW );

    if (!file) return JNI_FALSE;
    p_create = dlsym( android, "ASurfaceTransaction_create" );
    p_delete = dlsym( android, "ASurfaceTransaction_delete" );
    p_acquire = dlsym( android, "ASurfaceControl_acquire" );
    p_release = dlsym( android, "ASurfaceControl_release" );
    p_set_time = dlsym( android, "ASurfaceTransaction_setDesiredPresentTime" );
    p_previous_release = dlsym( android, "ASurfaceTransactionStats_getPreviousReleaseFenceFd" );
    p_present_fence = dlsym( android, "ASurfaceTransactionStats_getPresentFenceFd" );
    if (p_create && p_delete && p_acquire && p_release && p_previous_release)
    {
        /* its JNI_OnLoad, which looks everything up, runs only when Java loads it */
        if (!dlopen( file, RTLD_NOW )) LOG( "%s", dlerror() );
        name = strrchr( file, '/' );
        search.name = name ? name + 1 : file;
        dl_iterate_phdr( swap_dlsym, &search );
    }
    (*env)->ReleaseStringUTFChars( env, path, file );
    LOG( "in between: %s", search.found ? "yes" : "no" );
    return search.found;
}

JNIEXPORT void JNICALL Java_app_amphora_sdk_internal_driver_PictureFilter_configure( JNIEnv *env, jobject self, jboolean is_sharp,
        jboolean is_steady, jboolean is_generate, jint width, jint height, jfloat hz, jint most )
{
    limit = most;
    sharp = is_sharp;
    steady = is_steady;
    generate = is_generate;
    screen_width = width;
    screen_height = height;
    screen_hz = hz;
}

/* Whether the graphics driver can make up pictures. */
JNIEXPORT jboolean JNICALL Java_app_amphora_sdk_internal_driver_PictureFilter_canGenerate( JNIEnv *env, jobject self )
{
    bool can;
    if (!gl_begin()) return JNI_FALSE;
    can = extrapolate != NULL;
    gl_end();
    return can;
}

/* How many pictures were made up so far. */
JNIEXPORT jint JNICALL Java_app_amphora_sdk_internal_driver_PictureFilter_made( JNIEnv *env, jobject self ) { return made; }

/* The rate pictures are held to, 0 for none. */
JNIEXPORT jint JNICALL Java_app_amphora_sdk_internal_driver_PictureFilter_held( JNIEnv *env, jobject self ) { return held; }
