package com.andreschardong.moneymonkey.data

import java.util.Locale

/**
 * ISO 3166-1 alpha-2 codes of the countries and territories a portfolio can be placed in, the same list as the
 * website (web/src/app/core/countries.ts). The server stores and checks the code; the names come from the phone,
 * in Canadian English.
 */
val COUNTRY_CODES: List<String> = (
    "AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV " +
    "BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES " +
    "ET FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE " +
    "IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY " +
    "MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU " +
    "NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM " +
    "SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM US UY UZ VA VC VE " +
    "VG VI VN VU WF WS XK YE YT ZA ZM ZW"
).split(" ")

/** "Canada" for CA; the code itself when the phone has no name for it. */
fun countryName(code: String): String =
    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.CANADA).ifEmpty { code }

/** Every country with its name, in alphabetical order of the names. */
val COUNTRIES: List<Pair<String, String>> by lazy { COUNTRY_CODES.map { it to countryName(it) }.sortedBy { it.second } }
