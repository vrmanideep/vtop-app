package com.vtop.logic

import android.content.Context
import android.util.Log
import com.vtop.core.FacultyStorage
import com.vtop.models.FacultyEntity
import com.vtop.models.FacultyOpenHour
import com.vtop.models.TimetableModel
import com.vtop.network.ApiConstants
import com.vtop.network.VtopClient
import com.vtop.telemetry.Telemetry
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.model.TelemetryStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

// Now holds the rich metadata directly from the API JSON
private data class ApiFacultyData(val image: String?, val email: String?, val office: String?, val research: String?)

data class FacultyDetails(
    val email: String?,
    val office: String?,
    val research: String?,
    val openHours: List<FacultyOpenHour>,
    val designation: String? = null,
    val department: String? = null,
    val school: String? = null,
    val mobileNumber: String? = null,
    val intercom: String? = null,
    val image: String? = null,
    val fetchedAt: Long = System.currentTimeMillis()
)

object FacultyMemoryCache {
    val cache = ConcurrentHashMap<Int, FacultyDetails>()
}

object FacultyScraper {

    private const val TAG = "FACULTY_SYNC"
    private const val PREFS_NAME = "VTOP_PREFS"
    private const val KEY_DETAIL_TS_PREFIX = "FACULTY_DETAIL_TS_"
    private const val REGISTERED_FACULTY_TTL_MS = 7L * 24 * 60 * 60 * 1000

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val TITLE_REGEX = Regex("(?i)\\b(dr|mr|ms|mrs|prof)\\b\\.?")
    private val NON_ALNUM_REGEX = Regex("[^a-zA-Z0-9 ]")
    private val WHITESPACE_REGEX = Regex("\\s+")

    private fun normalizeFacultyName(raw: String): String {
        return raw.replace(TITLE_REGEX, "")
            .replace(NON_ALNUM_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .lowercase()
    }

    private fun cleanWords(s: String): List<String> {
        return s.lowercase()
            .replace(Regex("[^a-z\\s]"), " ")
            .split(WHITESPACE_REGEX)
            .filter { it.isNotBlank() && it !in listOf("dr", "prof", "mr", "mrs", "ms") }
    }

    private fun levenshtein(a: String, b: String): Int {
        var cost = IntArray(a.length + 1) { it }
        var newCost = IntArray(a.length + 1) { 0 }
        for (i in 1..b.length) {
            newCost[0] = i
            for (j in 1..a.length) {
                val match = if (a[j - 1] == b[i - 1]) 0 else 1
                val replaceCost = cost[j - 1] + match
                val insertCost = cost[j] + 1
                val deleteCost = newCost[j - 1] + 1
                newCost[j] = minOf(insertCost, minOf(deleteCost, replaceCost))
            }
            val swap = cost; cost = newCost; newCost = swap
        }
        return cost[a.length]
    }

    // Unified Strict Matching Engine
    fun matchFaculty(query: String, facultyList: List<FacultyEntity>): FacultyEntity? {
        val srcWords = cleanWords(query)
        val srcSortedStr = srcWords.sorted().joinToString("")
        var bestMatch: FacultyEntity? = null
        var bestDistance = Int.MAX_VALUE

        for (faculty in facultyList) {
            val tgtWords = cleanWords(faculty.name)
            if (tgtWords.isEmpty()) continue

            val tgtSortedStr = tgtWords.sorted().joinToString("")

            if (srcSortedStr == tgtSortedStr) {
                return faculty
            }

            val commonWords = srcWords.intersect(tgtWords.toSet())
            val hasSignificantCommonWord = commonWords.any { it.length >= 4 }

            if (hasSignificantCommonWord && (commonWords.size == srcWords.size || commonWords.size == tgtWords.size)) {
                bestMatch = faculty
                bestDistance = 0
                continue
            }

            val dist = levenshtein(srcSortedStr, tgtSortedStr)
            val maxAllowed = if (srcSortedStr.length > 10) 2 else 1

            if (dist <= maxAllowed && dist < bestDistance && bestDistance != 0) {
                bestDistance = dist
                bestMatch = faculty
            }
        }
        return bestMatch
    }

    // Caches EmployeeSearch1ForStudent details for faculty of registered courses with a 7-day TTL
    suspend fun syncRegisteredFacultyDetails(
        context: Context,
        vtopClient: VtopClient,
        timetable: TimetableModel?
    ) = withContext(Dispatchers.IO) {
        if (timetable == null) return@withContext

        val registeredNames = timetable.scheduleMap.values
            .flatten()
            .mapNotNull { it.faculty?.trim() }
            .filter {
                it.isNotBlank() &&
                        it != "-" &&
                        !it.equals("TBD", ignoreCase = true) &&
                        !it.equals("N/A", ignoreCase = true)
            }
            .distinctBy { normalizeFacultyName(it) }

        if (registeredNames.isEmpty()) return@withContext

        val existingList = FacultyStorage.loadFaculty(context)
        val baseList = if (existingList.isNotEmpty()) {
            existingList
        } else {
            val downloaded = download(vtopClient)
            if (downloaded.isNotEmpty()) {
                FacultyStorage.saveFaculty(context, downloaded)
            }
            downloaded
        }

        if (baseList.isEmpty()) return@withContext

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val updatedById = baseList.associateBy { it.id }.toMutableMap()
        var fetchedCount = 0

        for (rawName in registeredNames) {
            val matched = matchFaculty(rawName, baseList) ?: continue
            val lastFetched = maxOf(
                matched.cachedAt,
                prefs.getLong("$KEY_DETAIL_TS_PREFIX${matched.id}", 0L)
            )
            val hasVtopDetails = (!matched.office.isNullOrBlank() || !matched.email.isNullOrBlank()) &&
                    !matched.school.isNullOrBlank()
            val isFresh = hasVtopDetails && (now - lastFetched) < REGISTERED_FACULTY_TTL_MS

            if (isFresh) {
                if (!FacultyMemoryCache.cache.containsKey(matched.id)) {
                    FacultyMemoryCache.cache[matched.id] = FacultyDetails(
                        email = matched.email,
                        office = matched.office,
                        research = matched.research,
                        openHours = matched.openHours.orEmpty(),
                        designation = matched.designation,
                        department = matched.department,
                        school = matched.school,
                        mobileNumber = matched.mobileNumber,
                        intercom = matched.intercom,
                        image = matched.image,
                        fetchedAt = lastFetched
                    )
                }
                continue
            }

            try {
                val details = fetchDetails(vtopClient, matched.id, forceRefresh = true)
                if (details != null) {
                    val ts = System.currentTimeMillis()
                    updatedById[matched.id] = matched.copy(
                        designation = details.designation?.takeIf { it.isNotBlank() } ?: matched.designation,
                        department = details.department?.takeIf { it.isNotBlank() } ?: matched.department,
                        school = details.school?.takeIf { it.isNotBlank() } ?: matched.school,
                        email = details.email?.takeIf { it.isNotBlank() } ?: matched.email,
                        office = details.office?.takeIf { it.isNotBlank() } ?: matched.office,
                        research = details.research?.takeIf { it.isNotBlank() } ?: matched.research,
                        image = details.image?.takeIf { it.isNotBlank() } ?: matched.image,
                        openHours = details.openHours.takeIf { it.isNotEmpty() } ?: matched.openHours,
                        mobileNumber = details.mobileNumber?.takeIf { it.isNotBlank() } ?: matched.mobileNumber,
                        intercom = details.intercom?.takeIf { it.isNotBlank() } ?: matched.intercom,
                        cachedAt = ts
                    )
                    prefs.edit().putLong("$KEY_DETAIL_TS_PREFIX${matched.id}", ts).apply()
                    fetchedCount++
                }
                delay(150.milliseconds)
            } catch (e: Exception) {
                Log.w(TAG, "Registered faculty fetch failed for ${matched.name} (${matched.id})", e)
            }
        }

        if (fetchedCount > 0) {
            val merged = baseList.map { updatedById[it.id] ?: it }
            FacultyStorage.saveFaculty(context, merged)
            Telemetry.log(
                level = TelemetryStatus.SUCCESS,
                tag = "Faculty",
                message = "Cached VTOP details for $fetchedCount registered course faculty",
                module = TelemetryModule.SYNC,
                metadata = mapOf(
                    "registeredCount" to registeredNames.size,
                    "fetchedCount" to fetchedCount
                )
            )
        }
    }

    // 1. Base Scrape: Pulls names from HTML and merges with full API JSON in parallel
    suspend fun download(vtopClient: VtopClient): List<FacultyEntity> = withContext(Dispatchers.IO) {
        Telemetry.log(TelemetryStatus.INFO, "Faculty", "Hybrid scrape started.", TelemetryModule.NETWORK)

        val htmlDeferred = async { vtopClient.fetchFacultiesRawHtml() }
        val apiDeferred = async {
            try {
                fetchApiDataMap()
            } catch (e: Exception) {
                Log.e("FACULTY_SYNC", "API Metadata fetch failed, falling back to HTML only", e)
                emptyMap<String, ApiFacultyData>()
            }
        }

        val html = htmlDeferred.await() ?: throw IOException("Failed to fetch HTML payload")
        val apiDataMap = apiDeferred.await()
        val precomputedApiEntries = apiDataMap.entries.map { (k, v) ->
            Triple(k, k.split(" ").filter { it.length > 2 }.toSet(), v)
        }

        val allFaculty = mutableListOf<FacultyEntity>()
        val rows = Jsoup.parse(html).select("div#4a table tr")

        for (i in 1 until rows.size) {
            val cols = rows[i].select("td")
            if (cols.size >= 4) {
                val name = cols[0].text().trim()
                val id = cols[3].select("button").attr("id").toIntOrNull() ?: continue
                val normName = normalizeFacultyName(name)

                // 1. Strict Match or Substring
                var apiData = apiDataMap[normName]
                    ?: precomputedApiEntries.firstOrNull { (k, _, _) -> k.contains(normName) || normName.contains(k) }?.third

                // 2. Aggressive Fallback: Check if they share at least 2 significant words
                if (apiData == null) {
                    val htmlWords = normName.split(" ").filter { it.length > 2 }
                    if (htmlWords.size >= 2) {
                        apiData = precomputedApiEntries.firstOrNull { (_, apiWordSet, _) ->
                            htmlWords.count { apiWordSet.contains(it) } >= 2
                        }?.third
                    }
                }

                allFaculty.add(
                    FacultyEntity(
                        id = id,
                        name = name,
                        designation = cols[1].text().trim().ifBlank { null },
                        department = cols[2].text().trim().ifBlank { null },
                        email = apiData?.email,
                        office = apiData?.office,
                        subDepartment = null,
                        research = apiData?.research,
                        image = apiData?.image,
                        openHours = null
                    )
                )
            }
        }
        allFaculty
    }

    // 2. Deep Scrape: Parses EmployeeSearch1ForStudent (Cabin, Email, School, Photo, Mobile, Intercom, Open Hours)
    suspend fun fetchDetails(
        vtopClient: VtopClient,
        empId: Int,
        forceRefresh: Boolean = false
    ): FacultyDetails? = withContext(Dispatchers.IO) {
        if (!forceRefresh && FacultyMemoryCache.cache.containsKey(empId)) {
            return@withContext FacultyMemoryCache.cache[empId]
        }

        val html = vtopClient.fetchFacultyDetailsRawHtml(empId.toString()) ?: return@withContext null
        val doc = Jsoup.parse(html)

        var email: String? = null
        var office: String? = null
        var research: String? = null
        var designation: String? = null
        var department: String? = null
        var school: String? = null
        var mobileNumber: String? = null
        var intercom: String? = null
        val openHours = mutableListOf<FacultyOpenHour>()

        val imgSrc = doc.selectFirst("div#showDetails img[src], table.table-bordered img[src]")
            ?.attr("src")
            ?.trim()
            ?.takeIf {
                it.isNotBlank() &&
                        !it.equals("null", ignoreCase = true) &&
                        !it.endsWith("base64,", ignoreCase = true) &&
                        !it.endsWith("base64,null", ignoreCase = true)
            }

        val tables = doc.select("table")
        for (table in tables) {
            val text = table.text().lowercase().replace(WHITESPACE_REGEX, " ")

            if (text.contains("e-mail") || text.contains("email") || text.contains("cabin") || text.contains("school")) {
                table.select("tr").forEach { row ->
                    val tds = row.select("td, th")
                    if (tds.size >= 2) {
                        val header = tds[0].text().lowercase().trim()
                        val value = tds[1].text().trim().takeIf { it.isNotBlank() && it != "-" }
                        when {
                            header.contains("e-mail") || header.contains("email") -> email = value
                            header.contains("cabin") || header.contains("office") -> office = value
                            header.contains("school") || header.contains("centre") -> school = value
                            header.contains("department") -> department = value
                            header.contains("designation") -> designation = value
                            header.contains("mobile") || header.contains("phone") -> mobileNumber = value
                            header.contains("intercom") -> intercom = value
                            header.contains("research") -> research = value
                        }
                    }
                }
            }

            if (text.contains("open hours") || text.contains("weekday") || text.contains("hours")) {
                table.select("tr").forEach { row ->
                    val tds = row.select("td, th")
                    if (tds.size >= 2) {
                        val day = tds[0].text().trim()
                        val time = tds[1].text().trim()
                        if (day.isNotBlank() && time.isNotBlank() &&
                            !day.equals("Weekday", true) &&
                            !day.equals("Week Day", true) &&
                            !day.equals("Day", true) &&
                            !time.equals("Hours", true) &&
                            !time.equals("Timings", true)) {
                            val obj = FacultyOpenHour(day, time)
                            if (!openHours.contains(obj)) openHours.add(obj)
                        }
                    }
                }
            }
        }

        val details = FacultyDetails(
            email = email,
            office = office,
            research = research,
            openHours = openHours,
            designation = designation,
            department = department,
            school = school,
            mobileNumber = mobileNumber,
            intercom = intercom,
            image = imgSrc,
            fetchedAt = System.currentTimeMillis()
        )
        FacultyMemoryCache.cache[empId] = details
        details
    }

    private fun parseStrapiPage(bodyStr: String, targetMap: MutableMap<String, ApiFacultyData>): Int {
        val root = JSONObject(bodyStr)
        val pageCount = root.optJSONObject("meta")?.optJSONObject("pagination")?.optInt("pageCount", 1) ?: 1
        val data = root.optJSONArray("data") ?: return pageCount
        val baseDomain = ApiConstants.FACULTY_API.toHttpUrl().let { "${it.scheme}://${it.host}" }

        for (i in 0 until data.length()) {
            val attrs = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue

            var photoUrl = attrs.optJSONObject("Photo")?.optJSONObject("data")?.optJSONObject("attributes")?.optString("url")
            if (photoUrl?.startsWith("/") == true) {
                photoUrl = baseDomain + photoUrl
            }
            val email = attrs.optString("EMAIL").ifBlank { null }
            val office = attrs.optString("Office_Address").ifBlank { null }
            val research = attrs.optString("Research_area_of_specialization").ifBlank { null }
            val name = attrs.optString("Name", "")

            if (name.isNotBlank()) {
                targetMap[normalizeFacultyName(name)] = ApiFacultyData(photoUrl, email, office, research)
            }
        }
        return pageCount
    }

    private suspend fun fetchApiDataMap(): Map<String, ApiFacultyData> = coroutineScope {
        val apiMap = ConcurrentHashMap<String, ApiFacultyData>()

        fun fetchPage(page: Int): String? {
            val url = ApiConstants.FACULTY_API.toHttpUrl().newBuilder()
                .addQueryParameter("populate[Photo][populate]", "*")
                .addQueryParameter("pagination[page]", page.toString())
                .addQueryParameter("pagination[pageSize]", "100")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${ApiConstants.FACULTY_BEARER}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                return response.body?.string()
            }
        }

        val firstBody = fetchPage(1) ?: return@coroutineScope apiMap
        val totalPages = parseStrapiPage(firstBody, apiMap)

        if (totalPages > 1) {
            (2..totalPages).map { page ->
                async(Dispatchers.IO) {
                    fetchPage(page)?.let { parseStrapiPage(it, apiMap) }
                }
            }.forEach { it.await() }
        }
        apiMap
    }
}