package com.amurcanov.tgwsproxy

/** Single source of truth for selectable and service-supported YouTube bypass profiles. */
internal object YouTubeBypassProfileCatalog {
    const val ORIGINAL_CLIENT_HELLO_PROFILE_ID = 7
    const val SNI_OFFSET_TWO_PROFILE_ID = 8
    const val RANDOMIZED_FAKE_TLS_PROFILE_ID = 9
    const val GOOGLEVIDEO_MULTI_SPLIT_PROFILE_ID = 10
    const val RANDOM_FAKE_SNI_SPLIT_PROFILE_ID = 11
    const val ORIGINAL_FAKE_MULTI_SPLIT_PROFILE_ID = 12
    const val RANDOM_FAKE_MULTI_SPLIT_PROFILE_ID = 13
    const val ORIGINAL_FAKE_SNI_MULTI_SPLIT_PROFILE_ID = 14
    const val RANDOM_FAKE_SNI_DISORDER_PROFILE_ID = 15
    const val SIMPLE_FAKE_TLS_PROFILE_ID = 16
    const val MAX_PROFILE_ID = SIMPLE_FAKE_TLS_PROFILE_ID

    data class Profile(val id: Int, val labelRes: Int, val name: String)

    val profiles = listOf(
        Profile(0, R.string.youtube_method_split_tls, "Разделение SNI и TLS-записи"),
        Profile(1, R.string.youtube_method_disorder_tls, "Разделение и переупорядочивание TLS-пакетов"),
        Profile(2, R.string.youtube_method_tls_sni, "Разделение TLS-записи внутри SNI"),
        Profile(3, R.string.youtube_method_fake_tls, "Fake TLS (TTL 8)"),
        Profile(4, R.string.youtube_method_multi_split, "Разделение ClientHello в нескольких точках"),
        Profile(5, R.string.youtube_method_multi_disorder, "Переупорядочивание частей ClientHello"),
        Profile(6, R.string.youtube_method_fake_tls_sni, "Fake TLS с SNI Google"),
        Profile(ORIGINAL_CLIENT_HELLO_PROFILE_ID, R.string.youtube_method_original_client_hello, "TLS с исходной структурой ClientHello"),
        Profile(SNI_OFFSET_TWO_PROFILE_ID, R.string.youtube_method_sni_offset, "Разделение около SNI + 2"),
        Profile(RANDOMIZED_FAKE_TLS_PROFILE_ID, R.string.youtube_method_randomized_fake_tls, "Рандомизированный Fake TLS"),
        Profile(GOOGLEVIDEO_MULTI_SPLIT_PROFILE_ID, R.string.youtube_method_googlevideo_multi_split, "Fake TLS с несколькими разделениями"),
        Profile(RANDOM_FAKE_SNI_SPLIT_PROFILE_ID, R.string.youtube_method_random_fake_sni_split, "Случайный Fake TLS с разделением SNI"),
        Profile(ORIGINAL_FAKE_MULTI_SPLIT_PROFILE_ID, R.string.youtube_method_original_fake_multi_split, "Исходный Fake TLS с двумя разделениями"),
        Profile(RANDOM_FAKE_MULTI_SPLIT_PROFILE_ID, R.string.youtube_method_random_fake_multi_split, "Случайный Fake TLS с несколькими разделениями"),
        Profile(ORIGINAL_FAKE_SNI_MULTI_SPLIT_PROFILE_ID, R.string.youtube_method_original_fake_sni_multi_split, "Исходный Fake TLS с разрезами в SNI"),
        Profile(RANDOM_FAKE_SNI_DISORDER_PROFILE_ID, R.string.youtube_method_random_fake_sni_disorder, "Случайный Fake TLS с переупорядочиванием"),
        Profile(SIMPLE_FAKE_TLS_PROFILE_ID, R.string.youtube_method_simple_fake_tls, "Простой Fake TLS без разделения")
    )

    val profileIds: List<Int> = profiles.map { it.id }

    /** Test newer video-focused stream variants first, then retain every earlier profile as fallback. */
    val automaticProfileIds: List<Int> =
        (GOOGLEVIDEO_MULTI_SPLIT_PROFILE_ID..MAX_PROFILE_ID).toList() +
            (0 until GOOGLEVIDEO_MULTI_SPLIT_PROFILE_ID).toList()
}
