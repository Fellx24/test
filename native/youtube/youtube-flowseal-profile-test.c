#include "youtube-flowseal-profile.h"

static int same_text(const char *left, const char *right)
{
    while (*left && *left == *right) {
        ++left;
        ++right;
    }
    return *left == *right;
}

static unsigned int profile_args(int profile_id, const char **args)
{
    unsigned int count = 0;
#define APPEND_TEST_ARG(value) args[count++] = value;
    switch (profile_id) {
        case 7: YOUTUBE_FLOWSEAL_PROFILE_ARGS(7, APPEND_TEST_ARG) break;
        case 8: YOUTUBE_FLOWSEAL_PROFILE_ARGS(8, APPEND_TEST_ARG) break;
        case 9: YOUTUBE_FLOWSEAL_PROFILE_ARGS(9, APPEND_TEST_ARG) break;
        default: return 0;
    }
#undef APPEND_TEST_ARG
    return count;
}

int main(void)
{
    const char *expected[][YOUTUBE_FLOWSEAL_MAX_PROFILE_ARGS] = {
        {"--fake=-1", "--ttl=8", "--fake-tls-mod=orig", "--fake-sni=www.google.com", "--tlsrec=1+s", "--tlsrec=0+sm"},
        {"--split=2+s", "--fake=-1", "--ttl=8", "--fake-tls-mod=orig", "--fake-sni=www.google.com", "--tlsrec=2+s"},
        {"--fake=-1", "--ttl=8", "--fake-tls-mod=rand", "--fake-sni=www.google.com", "--tlsrec=1+s", 0}
    };
    const unsigned int counts[] = {6, 6, 5};
    const int ids[] = {7, 8, 9};

    for (unsigned int profile = 0; profile < sizeof(ids) / sizeof(ids[0]); ++profile) {
        const char *args[YOUTUBE_FLOWSEAL_MAX_PROFILE_ARGS];
        unsigned int count = profile_args(ids[profile], args);
        if (count != counts[profile]) return 1;
        for (unsigned int i = 0; i < count; ++i) {
            if (!same_text(args[i], expected[profile][i])) return 2;
        }
    }
    return 0;
}
