package com.amurcanov.tgwsproxy

/** Single source of truth for selectable and service-supported YouTube bypass profiles. */
internal object YouTubeBypassProfileCatalog {
    const val FLOWSEAL_INSPIRED_PROFILE_ID = 7
    const val FLOWSEAL_ALT2_INSPIRED_PROFILE_ID = 8
    const val FLOWSEAL_RANDOM_FAKE_PROFILE_ID = 9
    const val MAX_PROFILE_ID = FLOWSEAL_RANDOM_FAKE_PROFILE_ID

    data class Profile(val id: Int, val labelRes: Int, val name: String)

    val profiles = listOf(
        Profile(0, R.string.youtube_method_split_tls, "Разделение SNI и TLS-записи"),
        Profile(1, R.string.youtube_method_disorder_tls, "Разделение и переупорядочивание TLS-пакетов"),
        Profile(2, R.string.youtube_method_tls_sni, "Разделение TLS-записи внутри SNI"),
        Profile(3, R.string.youtube_method_fake_tls, "Fake TLS (TTL 8)"),
        Profile(4, R.string.youtube_method_multi_split, "Разделение ClientHello в нескольких точках"),
        Profile(5, R.string.youtube_method_multi_disorder, "Переупорядочивание частей ClientHello"),
        Profile(6, R.string.youtube_method_fake_tls_sni, "Fake TLS с SNI Google"),
        Profile(FLOWSEAL_INSPIRED_PROFILE_ID, R.string.youtube_method_flowseal_inspired, "Flowseal ALT1-style (приближённый)"),
        Profile(FLOWSEAL_ALT2_INSPIRED_PROFILE_ID, R.string.youtube_method_flowseal_alt2_inspired, "Flowseal-style SNI + 2 split (приближённый)"),
        Profile(FLOWSEAL_RANDOM_FAKE_PROFILE_ID, R.string.youtube_method_flowseal_random_fake, "Flowseal-style randomized fake TLS (приближённый)")
    )

    val profileIds: List<Int> = profiles.map { it.id }
}
