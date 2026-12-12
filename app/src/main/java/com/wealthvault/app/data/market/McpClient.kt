package com.wealthvault.app.data.market

import com.wealthvault.app.domain.market.NseQuoteParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

class McpException(message: String) : IOException(message)

/** A tool as advertised by tools/list: its name, the names of its string arguments (required first) and their full schema. */
data class McpTool(
    val name: String,
    val description: String,
    val stringArgs: List<String>,
    val args: List<com.wealthvault.app.domain.market.ArgSpec> = emptyList(),
)

/**
 * Minimal MCP client over Streamable HTTP (JSON-RPC 2.0 POSTs): initialize → initialized →
 * tools/list / tools/call. Handles JSON or SSE replies and the Mcp-Session-Id header, and starts
 * a new session once if the server forgets ours. Results are returned as plain Kotlin trees
 * (Map / List / String / Number) for the tolerant parsers in the domain layer.
 */
class McpClient(
    private val http: OkHttpClient,
    val endpoint: String,
    private val bearerToken: String? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    @Volatile private var sessionId: String? = null
    @Volatile private var initialized = false
    @Volatile private var tools: List<McpTool>? = null
    private val ids = AtomicLong(1)

    private class SessionExpired : IOException("MCP session expired")

    suspend fun listTools(): List<McpTool> {
        tools?.let { return it }
        val result = withSession { call("tools/list", buildJsonObject {}) } as? JsonObject
        val list = (result?.get("tools") as? JsonArray).orEmpty().mapNotNull { t ->
            val o = t as? JsonObject ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val schema = o["inputSchema"] as? JsonObject
            val props = (schema?.get("properties") as? JsonObject).orEmpty()
            val required = (schema?.get("required") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
            val strings = props.filter { (_, v) -> ((v as? JsonObject)?.get("type") as? JsonPrimitive)?.content.let { it == null || it == "string" } }.keys
            val specs = props.map { (k, v) ->
                val p = v as? JsonObject
                fun strings(e: JsonElement?): List<String> = when (e) {
                    is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.content }
                    is JsonNull -> emptyList()
                    is JsonPrimitive -> listOf(e.content)
                    else -> emptyList()
                }
                // enum, or anyOf/oneOf of consts
                val alts = listOf("anyOf", "oneOf").flatMap { key -> (p?.get(key) as? JsonArray).orEmpty().mapNotNull { a ->
                    ((a as? JsonObject)?.get("const") as? JsonPrimitive)?.content
                } }
                com.wealthvault.app.domain.market.ArgSpec(
                    name = k, required = k in required,
                    enum = strings(p?.get("enum")) + alts,
                    description = (p?.get("description") as? JsonPrimitive)?.content.orEmpty(),
                    default = (p?.get("default") as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content,
                    examples = strings(p?.get("examples")),
                )
            }.sortedBy { if (it.required) 0 else 1 }
            McpTool(name, o["description"]?.jsonPrimitive?.content.orEmpty(), strings.sortedBy { if (it in required) 0 else 1 }, specs)
        }
        tools = list
        return list
    }

    /** Calls a tool and returns its result as a plain tree; tool errors become [McpException]. */
    suspend fun callTool(name: String, args: Map<String, String>): Any? {
        val result = withSession {
            call("tools/call", buildJsonObject {
                put("name", name)
                putJsonObject("arguments") { args.forEach { (k, v) -> put(k, v) } }
            })
        } as? JsonObject ?: throw McpException("Unexpected reply from $endpoint")
        val text = (result["content"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.content }
        if (result["isError"]?.jsonPrimitive?.booleanOrNull == true) throw McpException(text ?: "Tool $name failed")
        val tree = result["structuredContent"]?.let { toTree(it) }
            ?: text?.let { t -> runCatching { toTree(json.parseToJsonElement(t)) }.getOrElse { t } }
        NseQuoteParser.error(tree)?.let { throw McpException(it) }
        return tree
    }

    private suspend fun <T> withSession(block: () -> T): T = withContext(Dispatchers.IO) {
        ensureSession()
        try {
            block()
        } catch (e: SessionExpired) {
            initialized = false; sessionId = null
            ensureSession()
            block()
        }
    }

    private suspend fun ensureSession() = lock.withLock {
        if (initialized) return@withLock
        call("initialize", buildJsonObject {
            put("protocolVersion", PROTOCOL)
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") { put("name", "WealthVault"); put("version", "1.0") }
        })
        runCatching { post(buildJsonObject { put("jsonrpc", "2.0"); put("method", "notifications/initialized") }).close() }
        initialized = true
    }

    private fun post(payload: JsonObject): okhttp3.Response {
        val req = Request.Builder().url(endpoint)
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
            .apply {
                sessionId?.let { header("Mcp-Session-Id", it) }
                bearerToken?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
            }
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute()
    }

    private fun call(method: String, params: JsonObject): JsonElement {
        val id = ids.getAndIncrement()
        post(buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("method", method); put("params", params) }).use { resp ->
            resp.header("Mcp-Session-Id")?.let { sessionId = it }
            if (resp.code == 404 && sessionId != null && method != "initialize") throw SessionExpired()
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw McpException(
                    when (resp.code) {
                        401, 403 -> "Access refused (${resp.code}). The server may block VPNs or foreign networks, or need a token"
                        429 -> "Rate-limited; try again in a minute"
                        else -> "Server error ${resp.code}"
                    },
                )
            }
            val msg = json.parseToJsonElement(NseQuoteParser.jsonRpcBody(body, resp.header("Content-Type"))).jsonObject
            msg["error"]?.takeIf { it !is JsonNull }?.let { err ->
                val text = (err as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: err.toString()
                if (text.contains("session", true) && method != "initialize") throw SessionExpired()
                throw McpException(text)
            }
            return msg["result"] ?: JsonNull
        }
    }

    private fun toTree(e: JsonElement): Any? = jsonToTree(e)

    companion object { const val PROTOCOL = "2025-03-26" }
}

/** kotlinx JSON → plain Kotlin tree (Map / List / String / Long / Double / Boolean / null). */
fun jsonToTree(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonObject -> e.mapValues { jsonToTree(it.value) }
    is JsonArray -> e.map { jsonToTree(it) }
    else -> {
        val p = e as JsonPrimitive
        if (p.isString) p.content else p.longOrNull ?: p.doubleOrNull ?: p.booleanOrNull ?: p.content
    }
}
