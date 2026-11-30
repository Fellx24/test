#ifndef YOUTUBE_FLOWSEAL_PROFILE_H
#define YOUTUBE_FLOWSEAL_PROFILE_H

/* Shared argument manifests for stream-level approximations and their regression test. */
#define YOUTUBE_FLOWSEAL_ALT1_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--ttl=8") \
    ADD("--fake-tls-mod=orig") \
    ADD("--fake-sni=www.google.com") \
    ADD("--tlsrec=1+s") \
    ADD("--tlsrec=0+sm")

/* ALT2 uses absolute offset 2 plus packet tricks; Android approximates it at SNI+2. */
#define YOUTUBE_FLOWSEAL_ALT2_STREAM_ARGS(ADD) \
    ADD("--split=2+s") \
    ADD("--fake=-1") \
    ADD("--ttl=8") \
    ADD("--fake-tls-mod=orig") \
    ADD("--fake-sni=www.google.com") \
    ADD("--tlsrec=2+s")

/* Randomized ByeDPI fake TLS; this is a distinct stream-level fake, not packet parity. */
#define YOUTUBE_FLOWSEAL_RANDOM_FAKE_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--ttl=8") \
    ADD("--fake-tls-mod=rand") \
    ADD("--fake-sni=www.google.com") \
    ADD("--tlsrec=1+s")

#define YOUTUBE_FLOWSEAL_PROFILE_ARGS(profile_id, ADD) \
    YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT(profile_id, ADD)

#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT(profile_id, ADD) \
    YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_##profile_id(ADD)

#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_7(ADD) YOUTUBE_FLOWSEAL_ALT1_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_8(ADD) YOUTUBE_FLOWSEAL_ALT2_STREAM_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_9(ADD) YOUTUBE_FLOWSEAL_RANDOM_FAKE_ARGS(ADD)

#define YOUTUBE_FLOWSEAL_MAX_PROFILE_ARGS 6

#endif
