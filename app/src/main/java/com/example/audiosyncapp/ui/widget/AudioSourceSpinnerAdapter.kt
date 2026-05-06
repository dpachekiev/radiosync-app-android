package com.example.audiosyncapp.ui.widget

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.SpinnerAdapter
import android.widget.TextView
import androidx.core.view.isVisible
import com.example.audiosyncapp.ui.main.AudioSource
import com.radiosync.R

/**
 * Spinner con fila cerrada y dropdown custom; muestra parlante solo en la emisora activa (`activePlaybackStreamId`).
 */
class AudioSourceSpinnerAdapter(private val context: Context) : BaseAdapter(), SpinnerAdapter {

    private var items: List<AudioSource> = emptyList()

    var activePlaybackStreamId: String = ""
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    fun submit(list: List<AudioSource>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getCount(): Int = items.size

    override fun getItem(position: Int): AudioSource = items[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = false

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = inflateOrReuse(convertView, parent, R.layout.item_spinner_source_collapsed)
        bindRow(view, position)
        return view
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = inflateOrReuse(convertView, parent, R.layout.item_spinner_source_dropdown)
        bindRow(view, position)
        return view
    }

    private fun inflateOrReuse(convertView: View?, parent: ViewGroup, layoutId: Int): View {
        if (convertView != null && convertView.tag == layoutId) {
            return convertView
        }
        return LayoutInflater.from(context).inflate(layoutId, parent, false).apply { tag = layoutId }
    }

    private fun bindRow(row: View, position: Int) {
        val name = row.findViewById<TextView>(R.id.spinner_station_name)
        val speaker = row.findViewById<ImageView>(R.id.spinner_station_speaker_icon)
        val src = getItem(position)
        name.text = src.name

        val showSpeaker = activePlaybackStreamId.isNotEmpty() && src.id == activePlaybackStreamId
        speaker.isVisible = showSpeaker
        speaker.contentDescription =
            if (showSpeaker) context.getString(R.string.audio_active_stream_content_desc)
            else null
    }
}
