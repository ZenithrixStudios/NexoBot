package com.nexobot.app.llm

import com.nexobot.app.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class LlmFunctionCall(
    val name: String,
    val arguments: String = ""
)

@Serializable
data class LlmToolCall(
    val id: String,
    val type: String = "function",
    val function: LlmFunctionCall
)

@Serializable
data class LlmMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<LlmToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val name: String? = null
)

sealed class LlmResponse {
    data class Text(val content: String) : LlmResponse()
    data class ToolCalls(val calls: List<LlmToolCall>) : LlmResponse()
}

class LlmClient {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(130, TimeUnit.SECONDS)
        .build()

    suspend fun chat(settings: AppSettings, history: List<LlmMessage>): LlmResponse =
        withContext(Dispatchers.IO) {
            val endpoint = endpointFor(settings.baseUrl)
            val messagesJson = JsonArray(history.map { json.encodeToJsonElement(it) })
            val body = buildJsonObject {
                put("model", settings.model)
                put("messages", messagesJson)
                put("tools", toolsSchema())
                put("tool_choice", "auto")
                put("temperature", 0.2)
            }.toString()

            val requestBuilder = Request.Builder()
                .url(endpoint)
                .post(body.toRequestBody("application/json".toMediaType()))
                .header("Content-Type", "application/json")
            if (settings.apiKey.isNotBlank()) {
                requestBuilder.header("Authorization", "Bearer ${settings.apiKey.trim()}")
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(
                        "Model request failed (HTTP ${response.code}): ${responseBody.take(400)}"
                    )
                }
                parseResponse(responseBody)
            }
        }

    private fun endpointFor(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    private fun parseResponse(body: String): LlmResponse {
        val root = json.parseToJsonElement(body).jsonObject
        val choices = root["choices"]?.jsonArray ?: return LlmResponse.Text("")
        val first = choices.firstOrNull()?.jsonObject ?: return LlmResponse.Text("")
        val message = first["message"]?.jsonObject ?: return LlmResponse.Text("")
        val toolCalls = message["tool_calls"]?.jsonArray?.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val function = obj["function"]?.jsonObject ?: return@mapNotNull null
            val name = function["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val argsElement = function["arguments"]
            val args = when (argsElement) {
                is JsonPrimitive -> argsElement.contentOrNull ?: ""
                is JsonObject -> argsElement.toString()
                else -> ""
            }
            LlmToolCall(id = id, function = LlmFunctionCall(name = name, arguments = args))
        }.orEmpty()

        if (toolCalls.isNotEmpty()) return LlmResponse.ToolCalls(toolCalls)
        val content = message["content"]?.jsonPrimitive?.contentOrNull ?: ""
        return LlmResponse.Text(content)
    }

    private fun toolsSchema(): JsonArray = buildJsonArray {
        add(tool("run_shell_command", "Propose a shell command to run on the local Android device. It passes through NexoBot's safety guard and may require user approval.", buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("command") {
                    put("type", "string")
                    put("description", "Exact shell command to execute")
                }
                putJsonObject("working_dir") {
                    put("type", "string")
                    put("description", "Optional working directory path")
                }
            }
            putJsonArray("required") { add("command") }
        }))
        add(tool("read_file", "Read a text file inside the allowed workspace.", buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("path") {
                    put("type", "string")
                    put("description", "File path, relative to the workspace or absolute inside it")
                }
            }
            putJsonArray("required") { add("path") }
        }))
        add(tool("list_directory", "List files in a directory inside the allowed workspace.", buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("path") {
                    put("type", "string")
                    put("description", "Directory path (default '.')")
                }
            }
        }))
        add(tool("get_device_info", "Get basic Android device and workspace information.", buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        }))
        add(tool("list_tasks", "List saved quick routines/tasks.", buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        }))
    }

    private fun tool(name: String, description: String, parameters: JsonObject): JsonObject =
        buildJsonObject {
            put("type", "function")
            putJsonObject("function") {
                put("name", name)
                put("description", description)
                put("parameters", parameters)
            }
        }
}
