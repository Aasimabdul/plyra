package com.simbuild.plyra

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.simbuild.plyra.databinding.ItemRowBinding

data class Row(
    val title: String,
    val subtitle: String = "",
    val icon: Int = 0,
    val progress: Int = -1,
    val header: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
    val onClick: (() -> Unit)? = null
)

/** One lazy list used by every screen. */
class RowAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var rows: List<Row> = emptyList()

    fun submit(list: List<Row>) {
        rows = list
        notifyDataSetChanged()
    }

    override fun getItemCount() = rows.size
    override fun getItemViewType(position: Int) = if (rows[position].header) 1 else 0

    private class HeaderHolder(val text: TextView) : RecyclerView.ViewHolder(text)
    private class ItemHolder(val binding: ItemRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == 1) {
            val density = parent.resources.displayMetrics.density
            return HeaderHolder(TextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(-1, -2)
                setPadding(0, (12 * density).toInt(), 0, (4 * density).toInt())
                minHeight = (48 * density).toInt() // touch target for tappable headers
                gravity = android.view.Gravity.CENTER_VERTICAL
                setTextColor(context.getColor(R.color.muted))
                textSize = 13f
            })
        }
        return ItemHolder(ItemRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (holder is HeaderHolder) {
            holder.text.text = row.title
            holder.text.setOnClickListener(row.onClick?.let { action -> View.OnClickListener { action() } })
            holder.text.isClickable = row.onClick != null
            return
        }
        val b = (holder as ItemHolder).binding
        b.rowTitle.text = row.title
        b.rowSubtitle.text = row.subtitle
        b.rowSubtitle.visibility = if (row.subtitle.isEmpty()) View.GONE else View.VISIBLE
        b.rowProgress.visibility = if (row.progress < 0) View.GONE else View.VISIBLE
        b.rowProgress.progress = row.progress.coerceAtLeast(0)
        b.icon.visibility = if (row.icon == 0) View.GONE else View.VISIBLE
        if (row.icon != 0) b.icon.setImageResource(row.icon)
        b.root.setOnClickListener(row.onClick?.let { action -> View.OnClickListener { action() } })
        b.root.isClickable = row.onClick != null
        b.root.setOnLongClickListener(row.onLongClick?.let { action -> View.OnLongClickListener { action(); true } })
    }
}
