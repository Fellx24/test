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

/* Stream-level approximations of the seven later YouTube-oriented presets. */
#define YOUTUBE_VIDEO_EXP_MULTI_SPLIT_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--fake-tls-mod=rand") \
    ADD("--fake-sni=www.google.com") \
    ADD("--split=1+s") \
    ADD("--split=0+sm") \
    ADD("--tlsrec=1+s")

#define YOUTUBE_VIDEO_RANDOM_FAKE_SPLIT_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--fake-tls-mod=rand") \
    ADD("--fake-sni=www.google.com") \
    ADD("--split=2+s") \
    ADD("--tlsrec=2+s")

#define YOUTUBE_VIDEO_ORIGINAL_FAKE_MULTI_SPLIT_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--fake-tls-mod=orig") \
    ADD("--fake-sni=www.google.com") \
    ADD("--split=2+s") \
    ADD("--split=0+sm") \
    ADD("--tlsrec=2+s")

#define YOUTUBE_VIDEO_RANDOM_FAKE_MULTI_SPLIT_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--fake-tls-mod=rand") \
    ADD("--fake-sni=www.google.com") \
    ADD("--split=1+s") \
    ADD("--split=0+sm") \
    ADD("--tlsrec=2+s")

#define YOUTUBE_VIDEO_ORIGINAL_FAKE_SNI_SPLIT_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--fake-tls-mod=orig") \
    ADD("--fake-sni=www.google.com") \
    ADD("--split=2+s") \
    ADD("--split=3+s") \
    ADD("--tlsrec=3+s")

#define YOUTUBE_VIDEO_RANDOM_FAKE_DISORDER_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--fake-tls-mod=rand") \
    ADD("--fake-sni=www.google.com") \
    ADD("--disorder=1+s") \
    ADD("--disorder=0+sm") \
    ADD("--tlsrec=1+s")

#define YOUTUBE_VIDEO_SIMPLE_FAKE_ARGS(ADD) \
    ADD("--fake=-1") \
    ADD("--ttl=8") \
    ADD("--fake-tls-mod=orig") \
    ADD("--fake-sni=www.google.com")

#define YOUTUBE_FLOWSEAL_PROFILE_ARGS(profile_id, ADD) \
    YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT(profile_id, ADD)

#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT(profile_id, ADD) \
    YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_##profile_id(ADD)

#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_7(ADD) YOUTUBE_FLOWSEAL_ALT1_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_8(ADD) YOUTUBE_FLOWSEAL_ALT2_STREAM_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_9(ADD) YOUTUBE_FLOWSEAL_RANDOM_FAKE_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_10(ADD) YOUTUBE_VIDEO_EXP_MULTI_SPLIT_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_11(ADD) YOUTUBE_VIDEO_RANDOM_FAKE_SPLIT_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_12(ADD) YOUTUBE_VIDEO_ORIGINAL_FAKE_MULTI_SPLIT_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_13(ADD) YOUTUBE_VIDEO_RANDOM_FAKE_MULTI_SPLIT_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_14(ADD) YOUTUBE_VIDEO_ORIGINAL_FAKE_SNI_SPLIT_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_15(ADD) YOUTUBE_VIDEO_RANDOM_FAKE_DISORDER_ARGS(ADD)
#define YOUTUBE_FLOWSEAL_PROFILE_ARGS_SELECT_16(ADD) YOUTUBE_VIDEO_SIMPLE_FAKE_ARGS(ADD)

#define YOUTUBE_FLOWSEAL_MAX_PROFILE_ARGS 6

#endif
