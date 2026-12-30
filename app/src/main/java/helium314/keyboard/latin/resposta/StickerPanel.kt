// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.dpToPx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Takes the place of the letters and shows the user's own GIFs and stickers. */
class StickerPanel(context: Context, attrs: AttributeSet?) : KeyboardPanel(context, attrs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var files = emptyList<File>()
    private var removing: File? = null

    private val grid = RecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, 4)
        adapter = StickerAdapter()
    }
    private val hint = text(context.getString(R.string.stickers_hint), 14f)

    init {
        orientation = VERTICAL
        val bottom = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(button(context.getString(R.string.stickers_back)) { hide() }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).margins())
            addView(button(context.getString(R.string.stickers_add)) {
                ime.requestHideSelf(0)
                context.startActivity(Intent(context, StickerImportActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 2f).margins())
        }
        val content = FrameLayout(context)
        content.addView(grid)
        content.addView(hint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, 48.dpToPx(resources)))
    }

    override fun onShown() = reload()

    override fun onGone() {
        removing = null
    }

    private fun reload() {
        files = StickerStore.all(context)
        hint.isVisible = files.isEmpty()
        grid.adapter?.notifyDataSetChanged()
    }

    private fun onTap(file: File) {
        if (removing == file) {
            StickerStore.remove(file)
            removing = null
            return reload()
        }
        if (removing != null) {
            removing = null
            return reload()
        }
        if (!StickerStore.send(context, file, ime.currentInputConnection, ime.currentInputEditorInfo))
            KeyboardSwitcher.getInstance().showToast(context.getString(R.string.stickers_not_accepted), true)
    }

    private inner class Cell(val image: ImageView, val label: TextView, root: View) : RecyclerView.ViewHolder(root) {
        var load: Job? = null
    }

    private inner class StickerAdapter : RecyclerView.Adapter<Cell>() {
        override fun getItemCount() = files.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
            val root = FrameLayout(context)
            val size = 84.dpToPx(resources)
            root.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, size)
            val pad = 5.dpToPx(resources)
            root.setPadding(pad, pad, pad, pad)
            val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            val label = text(context.getString(R.string.stickers_remove), 13f).apply {
                setPadding(0, 0, 0, 0)
                setBackgroundColor(0xD9B3261E.toInt())
            }
            root.addView(image)
            root.addView(label)
            return Cell(image, label, root)
        }

        override fun onBindViewHolder(holder: Cell, position: Int) {
            val file = files[position]
            holder.load?.cancel()
            holder.image.setImageDrawable(null)
            holder.label.isVisible = removing == file
            holder.itemView.contentDescription = context.getString(R.string.stickers)
            holder.itemView.setOnClickListener { onTap(file) }
            holder.itemView.setOnLongClickListener {
                removing = file
                notifyDataSetChanged()
                true
            }
            holder.load = scope.launch {
                val drawable = withContext(Dispatchers.IO) { load(file) }
                holder.image.setImageDrawable(drawable)
                (drawable as? Animatable)?.start()
            }
        }

        override fun onViewRecycled(holder: Cell) {
            holder.load?.cancel()
            holder.image.setImageDrawable(null)
        }
    }

    private fun load(file: File): Drawable? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val target = 84.dpToPx(resources)
                val scale = target.toFloat() / maxOf(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        else BitmapDrawable(resources, BitmapFactory.decodeFile(file.absolutePath))
    } catch (_: Exception) { null }
}
