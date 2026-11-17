package dev.abhibansal.freeisland

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.drawable.Icon

/** Sender and body from the same incoming message. Null means use the notification's ordinary fields. */
internal data class MessagePreview(val title: CharSequence, val text: CharSequence?, val icon: Icon?)

internal fun messagePreview(context: Context, notification: Notification): MessagePreview? = runCatching {
    val extras = notification.extras
    @Suppress("DEPRECATION")
    val parcels = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return@runCatching null
    val messages = Notification.MessagingStyle.Message.getMessagesFromBundleArray(parcels)
    val user = extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON, Person::class.java)
    // Null means a self reply; some apps instead supply their user Person explicitly.
    val incomingMessages = messages.filter { msg ->
        msg.senderPerson?.let { sender ->
            !sender.sameIdentity(user)
        } == true
    }
    val incoming = incomingMessages.lastOrNull()
    val message = incoming ?: messages.lastOrNull() ?: return@runCatching null
    // A self-only history is explicitly "You", never the contact whose large icon the app retained.
    val sender = message.senderPerson.takeIf { incoming != null }
    val name = if (incoming == null) context.getString(R.string.message_you)
        else sender?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.message_unknown_sender)
    val conversation = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.takeIf {
        extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, true) && it.isNotBlank()
    }
    val title = if (conversation != null && conversation.toString() != name.toString())
        context.getString(R.string.message_sender_conversation, name, conversation) else name
    // A textless attachment must not borrow a later self reply's body.
    val text = message.text?.takeIf { it.isNotBlank() }
        ?: context.getString(R.string.message_attachment).takeIf { message.dataMimeType != null }
    // URI icons can invoke a provider. Accept supplied images without fetching a sender picture through one.
    fun safe(icon: Icon?) = icon?.takeUnless { it.type == Icon.TYPE_URI || it.type == Icon.TYPE_URI_ADAPTIVE_BITMAP }
    // Some 1:1 apps supply their contact image only as largeIcon. Never borrow it for self-only,
    // nameless, group or mixed-sender histories, where it could identify the wrong person.
    val singleSender = incoming != null && !sender?.name.isNullOrBlank() && conversation == null &&
        !extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) && incomingMessages.all {
            it.senderPerson?.sameIdentity(sender) == true
        }
    val icon = safe(sender?.icon) ?: safe(notification.getLargeIcon()).takeIf { singleSender }
    MessagePreview(title, text, icon)
}.getOrNull()

/** Person.equals also compares avatar objects, whose bitmap identity changes across Binder delivery. */
private fun Person.sameIdentity(other: Person?): Boolean {
    if (other == null) return false
    if (!key.isNullOrBlank() && !other.key.isNullOrBlank()) return key == other.key
    if (!uri.isNullOrBlank() && !other.uri.isNullOrBlank()) return uri == other.uri
    // Names are the only available identity in some 1:1 apps. Never override a supplied stable identifier.
    return key.isNullOrBlank() && other.key.isNullOrBlank() && uri.isNullOrBlank() && other.uri.isNullOrBlank() &&
        !name.isNullOrBlank() && name.toString() == other.name?.toString()
}
