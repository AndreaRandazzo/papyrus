package io.github.andrearandazzo.papyrus.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.content.FileProvider
import java.io.File

/** Hands documents to other apps: a file, with read access to that one only, or an expiry date. */
object DocumentIntents {
    /** File types offered in the system file picker, for documents and attachments. */
    val IMPORTABLE_TYPES = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "image/*",
    )


    /** Returns false if no installed app can open this type of file. */
    fun open(context: Context, file: File, mimeType: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uriFor(context, file), mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    fun share(context: Context, file: File, mimeType: String) {
        val uri = uriFor(context, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData lets the permission reach the app picked in the chooser and shows a preview.
        send.clipData = ClipData.newRawUri(file.name, uri)
        context.startActivity(Intent.createChooser(send, null))
    }

    /**
     * Opens the calendar app's "new event" screen, filled in with an all-day event; the user saves
     * it there. Papyrus never reads or writes the calendar, so it needs no permission.
     * [utcMidnightMillis] is a day as documents store it. Returns false if there's no
     * calendar app.
     */
    fun addToCalendar(context: Context, title: String, utcMidnightMillis: Long): Boolean {
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, localNoon(utcDay(utcMidnightMillis)))
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    private fun uriFor(context: Context, file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}
