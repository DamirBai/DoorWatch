package com.dxmirby.doorwatch.presentation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class DoorRepository(
    private val store: SecureStore
) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun refreshToken(): DoorActionResult {
        return withContext(Dispatchers.IO) {
            login()
        }
    }

    suspend fun openDoor(): DoorActionResult {
        return withContext(Dispatchers.IO) {
            if (cookieHeader().isBlank()) {
                val loginResult = login()

                if (!loginResult.success) {
                    return@withContext loginResult
                }
            }

            val firstTry = openDoorRequest()

            if (firstTry.success) {
                return@withContext firstTry
            }

            if (firstTry.code == 401 || firstTry.code == 403) {
                val loginResult = login()

                if (!loginResult.success) {
                    return@withContext DoorActionResult(
                        success = false,
                        message = "Не удалось обновить токен",
                        code = loginResult.code
                    )
                }

                return@withContext openDoorRequest()
            }

            firstTry
        }
    }

    private fun login(): DoorActionResult {
        return try {
            if (CONTRACT == "Ваш_Контрактный_Договор" || CONTRACT.isBlank()) {
                return DoorActionResult(
                    success = false,
                    message = "Вставь договор",
                    code = 0
                )
            }

            if (PASSWORD == "Ваш_Пароль" || PASSWORD.isBlank()) {
                return DoorActionResult(
                    success = false,
                    message = "Вставь пароль",
                    code = 0
                )
            }

            val loginPageRequest = Request.Builder()
                .url(LOGIN_URL)
                .get()
                .addHeader("Accept", HTML_ACCEPT)
                .addHeader("User-Agent", USER_AGENT)
                .build()

            client.newCall(loginPageRequest).execute().use { response ->
                saveCookies(response.headers.values("Set-Cookie"))
            }

            val formBody = FormBody.Builder()
                .add("next", NEXT_VALUE)
                .add("contract", CONTRACT)
                .add("password", PASSWORD)
                .build()

            val loginRequest = Request.Builder()
                .url(LOGIN_URL)
                .post(formBody)
                .addHeader("Accept", HTML_ACCEPT)
                .addHeader("Origin", BASE_URL)
                .addHeader("Referer", LOGIN_URL)
                .addHeader("User-Agent", USER_AGENT)
                .addHeader("Cookie", cookieHeader())
                .build()

            client.newCall(loginRequest).execute().use { response ->
                saveCookies(response.headers.values("Set-Cookie"))

                val sessionId = getCookieMap()["sessionid"].orEmpty()
                val location = response.header("Location").orEmpty()
                val body = response.body?.string().orEmpty()

                if (response.code in 300..399 && location.contains("/office/") && sessionId.isNotBlank()) {
                    return DoorActionResult(
                        success = true,
                        message = "Токен обновлён",
                        code = response.code
                    )
                }

                if (response.code in 300..399 && sessionId.isNotBlank()) {
                    return DoorActionResult(
                        success = true,
                        message = "Токен обновлён",
                        code = response.code
                    )
                }

                if (response.code == 200 && sessionId.isNotBlank()) {
                    return DoorActionResult(
                        success = true,
                        message = "Токен обновлён",
                        code = response.code
                    )
                }

                DoorActionResult(
                    success = false,
                    message = "Ошибка входа: ${response.code}",
                    code = response.code,
                    debug = body.take(300)
                )
            }
        } catch (e: Exception) {
            DoorActionResult(
                success = false,
                message = "Ошибка сети при входе",
                code = 0,
                debug = e.message.orEmpty()
            )
        }
    }

    private fun openDoorRequest(): DoorActionResult {
        return try {
            val request = Request.Builder()
                .url(OPEN_URL)
                .get()
                .addHeader("Accept", "*/*")
                .addHeader("Referer", SKUD_URL)
                .addHeader("X-Requested-With", "XMLHttpRequest")
                .addHeader("User-Agent", USER_AGENT)
                .addHeader("Cookie", cookieHeader())
                .build()

            client.newCall(request).execute().use { response ->
                saveCookies(response.headers.values("Set-Cookie"))

                val body = response.body?.string().orEmpty()

                if (response.code == 401 || response.code == 403) {
                    return DoorActionResult(
                        success = false,
                        message = "Токен истёк",
                        code = response.code,
                        debug = body.take(300)
                    )
                }

                if (!response.isSuccessful) {
                    return DoorActionResult(
                        success = false,
                        message = "Ошибка открытия: ${response.code}",
                        code = response.code,
                        debug = body.take(300)
                    )
                }

                val opened = try {
                    JSONObject(body).optBoolean("result", false)
                } catch (e: Exception) {
                    false
                }

                if (opened) {
                    DoorActionResult(
                        success = true,
                        message = "Дверь открыта",
                        code = response.code,
                        debug = body
                    )
                } else {
                    DoorActionResult(
                        success = false,
                        message = "Не открылась",
                        code = response.code,
                        debug = body.take(300)
                    )
                }
            }
        } catch (e: Exception) {
            DoorActionResult(
                success = false,
                message = "Ошибка сети",
                code = 0,
                debug = e.message.orEmpty()
            )
        }
    }

    private fun saveCookies(setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return

        val map = getCookieMap()

        setCookieHeaders.forEach { header ->
            val firstPart = header.substringBefore(";").trim()
            val index = firstPart.indexOf("=")

            if (index > 0) {
                val name = firstPart.substring(0, index).trim()
                val value = firstPart.substring(index + 1).trim()

                if (name.isNotBlank() && value.isNotBlank()) {
                    map[name] = value
                }
            }
        }

        saveCookieMap(map)
    }

    private fun cookieHeader(): String {
        val map = getCookieMap()

        return map.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun getCookieMap(): MutableMap<String, String> {
        val raw = store.getString(COOKIES_KEY)

        if (raw.isBlank()) {
            return mutableMapOf()
        }

        return try {
            val json = JSONObject(raw)
            val result = mutableMapOf<String, String>()
            val keys = json.keys()

            while (keys.hasNext()) {
                val key = keys.next()
                result[key] = json.optString(key)
            }

            result
        } catch (e: Exception) {
            mutableMapOf()
        }
    }

    private fun saveCookieMap(map: Map<String, String>) {
        val json = JSONObject()

        map.forEach { entry ->
            json.put(entry.key, entry.value)
        }

        store.putString(COOKIES_KEY, json.toString())
    }

    companion object {
        private const val CONTRACT = "Ваш_Контрактный_Договор"
        private const val PASSWORD = "Ваш_Пароль"

        private const val BASE_URL = "https://dom.ufanet.ru"
        private const val LOGIN_URL = "$BASE_URL/login/"
        private const val SKUD_URL = "$BASE_URL/office/skud/"
        private const val OPEN_URL = "$BASE_URL/api/v0/skud/shared/173142/open/"

        private const val NEXT_VALUE = ""
        private const val COOKIES_KEY = "cookies_json"

        private const val HTML_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36 Edg/149.0.0.0"
    }
}