#include <jni.h>
#include <pthread.h>

#include "youtube-domains.h"
#include "youtube-flowseal-profile.h"

/* Use ByeDPI's command-line parser without installing process-wide signal handlers. */
#define main youtube_proxy_main
#define run run_youtube_socks
#include "main.c"
#undef run
#undef main

static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t ready = PTHREAD_COND_INITIALIZER;
static pthread_t worker;
static bool worker_started;
static bool running;
static int proxy_port;
static int stop_fd = -1;
static int proxy_profile;

int run_youtube_socks(const union sockaddr_u *address)
{
    union sockaddr_u local = *address;
    struct sockaddr_in bound;
    socklen_t size = sizeof(bound);
    local.in.sin_port = 0;

    int server = listen_socket(&local);
    if (server < 0) return -1;

    int shutdown_socket = fcntl(server, F_DUPFD_CLOEXEC, 0);
    if (shutdown_socket < 0 || getsockname(server, (struct sockaddr *)&bound, &size) < 0) {
        if (shutdown_socket >= 0) close(shutdown_socket);
        close(server);
        return -1;
    }

    pthread_mutex_lock(&lock);
    stop_fd = shutdown_socket;
    proxy_port = ntohs(bound.sin_port);
    pthread_cond_signal(&ready);
    pthread_mutex_unlock(&lock);
    return start_event_loop(server);
}

static void *proxy_worker(void *unused)
{
    char *args[32];
    int argc = 0;
    bool args_overflow = false;

#define APPEND_ARG(value) do { \
    if (argc < (int)(sizeof(args) / sizeof(args[0])) - 1) args[argc++] = (char *)(value); \
    else args_overflow = true; \
} while (0);

    (void)unused;
    static struct params defaults;
    static bool captured_defaults;
    if (!captured_defaults) {
        defaults = params;
        captured_defaults = true;
    }
    params = defaults;
    optind = 1;
    optreset = 1;

    APPEND_ARG("ciadpi");
    APPEND_ARG("--ip=127.0.0.1");
    APPEND_ARG("--proto=t");
    APPEND_ARG("--pf=443");
    APPEND_ARG("--hosts=:" YOUTUBE_DOMAINS " " DISCORD_DOMAINS " " DISCORD_EXACT_HOSTS
               " " ADDITIONAL_TLS_DOMAINS);

    switch (proxy_profile) {
        case 1:
            /* Split the SNI and disorder the first TLS records. */
            APPEND_ARG("--split=1+s");
            APPEND_ARG("--disorder=3+s");
            APPEND_ARG("--tlsrec=1+s");
            break;
        case 2:
            /* Fragment the TLS record in the middle of SNI. */
            APPEND_ARG("--tlsrec=3+s");
            break;
        case 3:
            /* Send a fake TLS ClientHello with a limited TTL. */
            APPEND_ARG("--fake=-1");
            APPEND_ARG("--ttl=8");
            break;
        case 4:
            /* zapret-style multisplit: split at the SNI start and midpoint. */
            APPEND_ARG("--split=1+s");
            APPEND_ARG("--split=0+sm");
            APPEND_ARG("--tlsrec=1+s");
            break;
        case 5:
            /* zapret-style multidisorder across multiple ClientHello positions. */
            APPEND_ARG("--disorder=1+s");
            APPEND_ARG("--disorder=0+sm");
            APPEND_ARG("--tlsrec=1+s");
            break;
        case 6:
            /* Fake TLS with a decoy SNI, combined with a TLS-record split. */
            APPEND_ARG("--fake=-1");
            APPEND_ARG("--ttl=8");
            APPEND_ARG("--fake-sni=www.google.com");
            APPEND_ARG("--tlsrec=1+s");
            break;
        case 7:
            /* Approximate Flowseal ALT1 in the TLS stream; not a packet-level port. */
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(7, APPEND_ARG)
            break;
        case 8:
            /* Substitute an SNI-relative split for ALT2's absolute offset; omit seqovl/IP-ID. */
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(8, APPEND_ARG)
            break;
        case 9:
            /* Distinct randomized fake-TLS stream strategy; packet-level parity is not implied. */
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(9, APPEND_ARG)
            break;
        case 10:
            /* Several TLS stream splits for the video-oriented experimental preset. */
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(10, APPEND_ARG)
            break;
        case 11:
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(11, APPEND_ARG)
            break;
        case 12:
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(12, APPEND_ARG)
            break;
        case 13:
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(13, APPEND_ARG)
            break;
        case 14:
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(14, APPEND_ARG)
            break;
        case 15:
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(15, APPEND_ARG)
            break;
        case 16:
            YOUTUBE_FLOWSEAL_PROFILE_ARGS(16, APPEND_ARG)
            break;
        default:
            /* Existing split plus TLS-record method. */
            APPEND_ARG("--split=1+s");
            APPEND_ARG("--tlsrec=1+s");
            break;
    }
    if (args_overflow) {
        pthread_mutex_lock(&lock);
        running = false;
        pthread_cond_signal(&ready);
        pthread_mutex_unlock(&lock);
        return NULL;
    }
    args[argc] = NULL;
    youtube_proxy_main(argc, args);
#undef APPEND_ARG

    pthread_mutex_lock(&lock);
    running = false;
    pthread_cond_signal(&ready);
    pthread_mutex_unlock(&lock);
    return NULL;
}

static void stop_proxy(void)
{
    pthread_mutex_lock(&lock);
    if (!worker_started) {
        pthread_mutex_unlock(&lock);
        return;
    }
    if (stop_fd >= 0) shutdown(stop_fd, SHUT_RDWR);
    pthread_mutex_unlock(&lock);

    pthread_join(worker, NULL);

    pthread_mutex_lock(&lock);
    if (stop_fd >= 0) close(stop_fd);
    stop_fd = -1;
    worker_started = false;
    proxy_port = 0;
    pthread_mutex_unlock(&lock);
}

JNIEXPORT jint JNICALL
Java_com_amurcanov_tgwsproxy_YoutubeDpi_start(JNIEnv *env, jobject self, jint profile)
{
    (void)env;
    (void)self;
    if (profile < 0 || profile > 16) return -1;

    pthread_mutex_lock(&lock);
    if (worker_started) {
        pthread_mutex_unlock(&lock);
        return -1;
    }
    proxy_profile = profile;
    proxy_port = 0;
    running = true;
    if (pthread_create(&worker, NULL, proxy_worker, NULL) != 0) {
        running = false;
        pthread_mutex_unlock(&lock);
        return -1;
    }
    worker_started = true;
    while (running && proxy_port == 0) pthread_cond_wait(&ready, &lock);
    int port = running ? proxy_port : -1;
    pthread_mutex_unlock(&lock);
    if (port < 0) stop_proxy();
    return port;
}

JNIEXPORT jboolean JNICALL
Java_com_amurcanov_tgwsproxy_YoutubeDpi_isRunning(JNIEnv *env, jobject self)
{
    (void)env;
    (void)self;
    pthread_mutex_lock(&lock);
    bool active = running;
    pthread_mutex_unlock(&lock);
    return active ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_amurcanov_tgwsproxy_YoutubeDpi_stop(JNIEnv *env, jobject self)
{
    (void)env;
    (void)self;
    stop_proxy();
}
