package com.nanu.chat.signalpoc.ui

import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.observe
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.NanuChatApp
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.net.ApiException
import java.util.concurrent.Executors

/**
 * Conversation screen. Loads local history, syncs newer messages via REST,
 * and opens a WebSocket for real-time delivery.
 */
class ChatActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val syncExecutor = Executors.newSingleThreadExecutor()

    private lateinit var container: AppContainer
    private var peerId: Long = 0
    private lateinit var peerName: String
    private lateinit var messagesAdapter: MessagesAdapter
    private lateinit var sendButton: Button
    private lateinit var inputField: EditText
    private lateinit var recycler: RecyclerView
    private lateinit var statusView: TextView
    private var wsClient: com.nanu.chat.signalpoc.net.WsClient? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        container = (application as NanuChatApp).container

        messagesAdapter = MessagesAdapter(container.userId())

        setContentView(buildLayout())

        container.chatDb.messageDao().observeAll().observe(this) { messages ->
            messagesAdapter.update(messages)
        }

        syncExecutor.execute(this::initialSync)

        connectWebSocket()
        
        // Fetch peers in background and handle peer selection
        syncExecutor.execute {
            try {
                val peers = container.api.peers()
                runOnUiThread {
                    if (peers.isEmpty()) {
                        showError("No peer found — only two accounts supported.")
                        finish()
                        return@runOnUiThread
                    }
                    peerId = peers[0].id
                    peerName = peers[0].username
                    supportActionBar?.title = peerName
                }
            } catch (e: Exception) {
                runOnUiThread {
                    showError("Failed to load peer: ${e.message}")
                    finish()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::messagesAdapter.isInitialized) return

        // Android may freeze or kill a backgrounded process, dropping the
        // WebSocket and missing pushes. Catch up over REST on every resume;
        // WsClient reconnects on its own when the socket fails.
        syncExecutor.execute(this::initialSync)
    }

    override fun onDestroy() {
        wsClient?.stop()
        executor.shutdownNow()
        syncExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun initialSync() {
        try {
            val maxServer = container.chatDb.messageDao().maxServerId() ?: 0L
            syncMessages(maxServer)
        } catch (e: Exception) {
            runOnUiThread { statusView.text = "Sync failed: ${e.message}" }
        }
    }

    private fun syncMessages(afterId: Long) {
        val page = container.api.listMessages(afterId, 100)
        var latest = afterId
        val dao = container.chatDb.messageDao()

        page.messages.forEach { dto ->
            if (!dao.existsByServerId(dto.id)) {
                val outgoing = dto.senderId == container.userId()
                val peer = if (outgoing) dto.recipientId else dto.senderId
                val text = try {
                    container.signal.decrypt(peer, android.util.Base64.decode(dto.ciphertext, android.util.Base64.NO_WRAP)) ?: "[undecryptable]"
                } catch (e: Exception) {
                    android.util.Log.e("ChatActivity", "sync decrypt failed for ${dto.id}", e)
                    "[undecryptable]"
                }
                val status = if (outgoing) "sent" else "delivered"
                dao.insert(ChatMessageEntity(
                    serverId = dto.id,
                    clientId = dto.clientMessageId,
                    peerId = peer,
                    body = text,
                    outgoing = outgoing,
                    timestamp = dto.timestamp,
                    status = status
                ))
            }
            if (dto.id > latest) latest = dto.id
        }

        if (page.hasMore) {
            syncMessages(latest)
        }
    }

    private fun connectWebSocket() {
        wsClient = com.nanu.chat.signalpoc.net.WsClient(
            container.api.baseUrl,
            { container.api.accessToken },
            object : com.nanu.chat.signalpoc.net.WsClient.Listener {
                override fun onOpen() {
                    runOnUiThread { statusView.text = "Connected" }
                }
                override fun onFrame(type: String, payload: org.json.JSONObject) {
                    when (type) {
                        "new_message" -> handleNewMessage(payload)
                        "message_read" -> { /* read receipts not rendered in MVP */ }
                        "typing" -> { /* typing indicator not rendered in MVP */ }
                        "error" -> runOnUiThread { statusView.text = "WS error: ${payload.optString("message")}" }
                    }
                }
                override fun onClosed() {
                    runOnUiThread { statusView.text = "Disconnected" }
                }
            },
            onUnauthorized = { container.api.refreshAccessToken() }
        )
        wsClient?.start()
    }

    private fun handleNewMessage(payload: org.json.JSONObject) {
        val id = payload.getLong("id")
        val sender = payload.getLong("sender_id")
        val ciphertextB64 = payload.getString("ciphertext")
        val clientMsgId = payload.getString("client_message_id")
        val timestamp = payload.getLong("timestamp")

        if (container.chatDb.messageDao().existsByServerId(id)) return

        executor.execute {
            try {
                val text = container.signal.decrypt(sender, android.util.Base64.decode(ciphertextB64, android.util.Base64.NO_WRAP))
                if (text != null) {
                    container.chatDb.messageDao().insert(ChatMessageEntity(
                        serverId = id,
                        clientId = clientMsgId,
                        peerId = sender,
                        body = text,
                        outgoing = false,
                        timestamp = timestamp,
                        status = "delivered"
                    ))
                }
            } catch (e: Exception) {
                // Log but don't crash; message will be retried on next sync.
                android.util.Log.w("ChatActivity", "decrypt failed", e)
            }
        }
    }

    private fun sendMessage() {
        val text = inputField.text.toString().trim()
        if (text.isEmpty()) return

        inputField.setText("")
        val clientMsgId = java.util.UUID.randomUUID().toString()

        container.chatDb.messageDao().insert(ChatMessageEntity(
            serverId = null,
            clientId = clientMsgId,
            peerId = peerId,
            body = text,
            outgoing = true,
            timestamp = System.currentTimeMillis() / 1000,
            status = "pending"
        ))

        executor.execute {
            try {
                val ciphertext = container.signal.encrypt(peerId, text, container.api)
                val sent = container.api.sendMessage(
                    recipientId = peerId,
                    ciphertextB64 = android.util.Base64.encodeToString(ciphertext, android.util.Base64.NO_WRAP),
                    clientMessageId = clientMsgId,
                    messageType = "text",
                    mediaKind = "text"
                )
                // Find the local row we just inserted (by clientId) and mark it sent
                val dao = container.chatDb.messageDao()
                val row = dao.findByClientId(clientMsgId)
                row?.let { dao.markSent(it.id, sent.id, sent.timestamp) }
            } catch (e: Exception) {
                android.util.Log.e("ChatActivity", "send failed for $clientMsgId", e)
                val dao = container.chatDb.messageDao()
                val row = dao.findByClientId(clientMsgId)
                row?.let { dao.markFailed(it.id) }
            }
        }
    }

    private fun showError(msg: String) {
        runOnUiThread {
            statusView.text = msg
            statusView.setTextColor(0xFFFF0000.toInt())
        }
    }

    private fun buildLayout(): View {
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@ChatActivity)
            adapter = messagesAdapter
        }
        root.addView(recycler, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { bottomMargin = dp(8) })

        statusView = TextView(this).apply {
            text = "Connecting…"
            textSize = 12f
        }
        root.addView(statusView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        inputField = EditText(this).apply {
            hint = "Message"
            inputType = InputType.TYPE_CLASS_TEXT
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                    sendMessage()
                    true
                } else false
            }
        }
        inputRow.addView(inputField, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))

        sendButton = Button(this).apply {
            text = "Send"
            setOnClickListener { sendMessage() }
        }
        inputRow.addView(sendButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(8) })

        root.addView(inputRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val scroll = ScrollView(this)
        scroll.addView(root)
        return scroll
    }
}

/** RecyclerView adapter for the message list. */
class MessagesAdapter(
    private val selfId: Long
) : RecyclerView.Adapter<MessagesAdapter.VH>() {

    private var items: List<ChatMessageEntity> = emptyList()

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view.findViewById(android.R.id.text1)
        val meta: TextView = view.findViewById(android.R.id.text2)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH {
        val layout = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 12)
        }
        val text = TextView(parent.context).apply {
            id = android.R.id.text1
            textSize = 16f
        }
        val meta = TextView(parent.context).apply {
            id = android.R.id.text2
            textSize = 12f
        }
        layout.addView(text)
        layout.addView(meta)
        return VH(layout)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val msg = items[position]
        val outgoing = msg.outgoing
        holder.text.text = msg.body
        val time = android.text.format.DateFormat.format(
            "HH:mm",
            if (msg.timestamp < 10_000_000_000L) msg.timestamp * 1000 else msg.timestamp
        )
        val status = if (outgoing) msg.status else ""
        holder.meta.text = "$time ${if (outgoing) "→" else "←"} $status"
        holder.text.setTextColor(if (outgoing) 0xFF000000.toInt() else 0xFF333333.toInt())
    }

    override fun getItemCount() = items.size

    fun update(newItems: List<ChatMessageEntity>) {
        items = newItems
        notifyDataSetChanged()
    }
}