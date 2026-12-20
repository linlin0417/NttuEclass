package tw.edu.irika.nttueclass.domain.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class Attachment(
    val name: String,
    val url: String,
    val sizeText: String = "",
    val mimeType: String = ""
)

fun encodeAttachments(attachments: List<Attachment>): String {
    if (attachments.isEmpty()) return "[]"
    val array = JSONArray()
    for (attachment in attachments) {
        val obj = JSONObject()
        obj.put("name", attachment.name)
        obj.put("url", attachment.url)
        obj.put("sizeText", attachment.sizeText)
        obj.put("mimeType", attachment.mimeType)
        array.put(obj)
    }
    return array.toString()
}

fun decodeAttachments(json: String): List<Attachment> {
    if (json.isBlank() || json == "[]") return emptyList()
    return runCatching {
        val array = JSONArray(json)
        buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(
                    Attachment(
                        name = obj.optString("name"),
                        url = obj.optString("url"),
                        sizeText = obj.optString("sizeText"),
                        mimeType = obj.optString("mimeType")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
