package com.nuvio.app.features.details

/** One person found by name. [department] is TMDB's "known for" department, such as Acting or Directing. */
internal data class PersonMatch(
    val id: Int,
    val name: String,
    val department: String?,
    val popularity: Double,
)

/**
 * The person a credit most likely means. Only a full-name match counts, so an unknown name opens nothing
 * instead of a stranger. Namesakes are split by the job ([isCrew]) first and popularity second.
 */
internal fun pickPersonByName(matches: List<PersonMatch>, name: String, isCrew: Boolean): PersonMatch? {
    val wanted = name.personNameKey()
    if (wanted.isEmpty()) return null
    return matches
        .filter { it.name.personNameKey() == wanted }
        .maxWithOrNull(
            compareBy<PersonMatch> { (it.department.equals("Acting", ignoreCase = true)) != isCrew }
                .thenBy { it.popularity },
        )
}

/** The cast entry for a director or writer name, so the press can reuse its TMDB id and photo. */
internal fun MetaDetails.creditPerson(name: String, role: String): MetaPerson =
    (cast.firstOrNull { it.name.personNameKey() == name.personNameKey() && it.tmdbId != null } ?: MetaPerson(name = name))
        .copy(role = role)

/** Same name with or without accents, dots and spaces: "Penélope Cruz" and "Penelope Cruz" match. */
private fun String.personNameKey(): String = buildString {
    for (char in this@personNameKey.lowercase()) {
        if (!char.isLetterOrDigit()) continue
        val plain = ACCENTED.indexOf(char)
        append(if (plain >= 0) UNACCENTED[plain] else char)
    }
}

private const val ACCENTED = "àáâãäåāăąçćčďèéêëēěęìíîïīłñńňòóôõöøōőřśšşťùúûüūůűýÿźżž"
private const val UNACCENTED = "aaaaaaaaacccdeeeeeeeiiiiilnnnoooooooorssstuuuuuuuyyzzz"
