package com.simbuild.plyra

import android.net.Uri
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.simbuild.plyra.databinding.ItemCardBinding
import com.simbuild.plyra.databinding.ItemRowBinding
import com.simbuild.plyra.databinding.ItemTileBinding

data class Row(
    val title: String,
    val subtitle: String = "",
    val icon: Int = 0,
    val progress: Int = -1,
    val header: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
    val thumb: Uri? = null,
    val style: Int = STYLE_LIST,
    val onClick: (() -> Unit)? = null
)

const val STYLE_LIST = 0
const val STYLE_STACK = 1
const val STYLE_GRID = 2
const val STYLE_PILL = 3

/** One lazy list used by every screen. */
class RowAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var rows: List<Row> = emptyList()

    fun submit(list: List<Row>) {
        rows = list
        notifyDataSetChanged()
    }

    override fun getItemCount() = rows.size
    override fun getItemViewType(position: Int) = if (rows[position].header) HEADER else rows[position].style

    /** Grid tiles take one column; everything else takes the whole width. */
    fun isTile(position: Int) = getItemViewType(position) == STYLE_GRID

    private class HeaderHolder(val text: TextView) : RecyclerView.ViewHolder(text)
    private class ItemHolder(
        root: View, val title: TextView, val subtitle: TextView, val icon: ImageView, val thumb: ImageView,
        val row: ItemRowBinding? = null
    ) : RecyclerView.ViewHolder(root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val holder = when (viewType) {
            HEADER -> {
                val density = parent.resources.displayMetrics.density
                HeaderHolder(TextView(parent.context).apply {
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                    setPadding(0, (12 * density).toInt(), 0, (4 * density).toInt())
                    minHeight = (48 * density).toInt() // touch target for tappable headers
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setTextColor(context.themeColor(R.attr.plyraMuted))
                    textSize = 13f
                })
            }
            STYLE_STACK -> ItemCardBinding.inflate(inflater, parent, false)
                .let { ItemHolder(it.root, it.rowTitle, it.rowSubtitle, it.icon, it.thumb) }
            STYLE_GRID -> ItemTileBinding.inflate(inflater, parent, false)
                .let { ItemHolder(it.root, it.rowTitle, it.rowSubtitle, it.icon, it.thumb) }
            else -> ItemRowBinding.inflate(inflater, parent, false)
                .let { ItemHolder(it.root, it.rowTitle, it.rowSubtitle, it.icon, it.thumb, it) }
        }
        if (holder is ItemHolder) {
            val view = holder.itemView
            // Content is solid; only the Stack view is drawn as a pile of cards.
            view.card(if (viewType == STYLE_PILL) 36 else 16, stack = viewType == STYLE_STACK)
            val ripple = TypedValue()
            view.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            view.foreground = view.context.getDrawable(ripple.resourceId)
            if (viewType == STYLE_PILL) holder.itemView.setPadding(view.paddingLeft * 2, view.paddingTop, view.paddingRight * 2, view.paddingBottom)
        }
        return holder
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (holder is HeaderHolder) {
            holder.text.text = row.title
            holder.text.setOnClickListener(row.onClick?.let { action -> View.OnClickListener { action() } })
            holder.text.isClickable = row.onClick != null
            return
        }
        val item = holder as ItemHolder
        item.title.text = row.title
        item.subtitle.text = row.subtitle
        item.subtitle.visibility = if (row.subtitle.isEmpty()) View.GONE else View.VISIBLE
        item.row?.let { b ->
            b.rowProgress.visibility = if (row.progress < 0) View.GONE else View.VISIBLE
            b.rowProgress.progress = row.progress.coerceAtLeast(0)
            b.picture.visibility = if (row.icon == 0) View.GONE else View.VISIBLE
            // A list row with a preview gets a wider picture box than a plain icon.
            val density = b.root.resources.displayMetrics.density
            val width = ((if (row.thumb != null) 72 else 28) * density).toInt()
            val height = ((if (row.thumb != null) 44 else 28) * density).toInt()
            if (b.picture.layoutParams.width != width) {
                b.picture.layoutParams = b.picture.layoutParams.also { it.width = width; it.height = height }
            }
        }
        if (row.icon != 0) item.icon.setImageResource(row.icon)
        item.icon.visibility = View.VISIBLE
        if (row.thumb == null) {
            item.thumb.tag = null
            item.thumb.setImageDrawable(null)
        } else {
            Thumbnails.load(item.thumb, row.thumb) { shown -> item.icon.visibility = if (shown) View.INVISIBLE else View.VISIBLE }
        }
        val view = item.itemView
        view.setOnClickListener(row.onClick?.let { action -> View.OnClickListener { action() } })
        view.isClickable = row.onClick != null
        view.setOnLongClickListener(row.onLongClick?.let { action -> View.OnLongClickListener { action(); true } })
    }

    private companion object {
        const val HEADER = -1
    }
}
