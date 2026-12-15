// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2015 Houssam Salem <houssam.salem.au@gmail.com>

package com.ichi2.anki.widgets

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ichi2.anki.R
import com.ichi2.anki.databinding.ItemDeckGridBinding
import com.ichi2.anki.deckpicker.DisplayDeckNode
import com.ichi2.anki.libanki.DeckId
import com.ichi2.utils.dp
import com.ichi2.anki.common.android.R as CommonR

/**
 * A [RecyclerView.Adapter] used to show the list of decks inside [com.ichi2.anki.DeckPicker].
 *
 * Decks are rendered as grid cards in a file-manager style: a deck that has subdecks is shown with a
 * fixed folder icon and opens its children when tapped, while a leaf deck is shown with a fixed deck
 * (file) icon and starts studying when tapped.
 *
 * @param onDeckSelected callback triggered when the user selects a leaf deck
 * @param onFolderSelected callback triggered when the user selects a folder, with its full deck name
 * @param onDeckCountsSelected callback triggered when the user selects the counts of a deck
 * @param onDeckContextRequested callback triggered when the user requested to see extra actions for
 * a deck. This consists in a context menu brought in by either a long touch or a right click.
 * @param onDeckRightClick callback triggered when the user right-clicks on a deck with a mouse
 */
class DeckAdapter(
    context: Context,
    private val onDeckSelected: (DeckId) -> Unit,
    private val onFolderSelected: (String) -> Unit,
    private val onDeckCountsSelected: (DeckId) -> Unit,
    private val onDeckContextRequested: (DeckId) -> Unit,
    private val onDeckRightClick: (DeckId, Float, Float) -> Unit,
) : ListAdapter<DisplayDeckNode, DeckAdapter.ViewHolder>(deckNodeDiffCallback) {
    private val layoutInflater = LayoutInflater.from(context)
    private val zeroCountColor: Int
    private val newCountColor: Int
    private val learnCountColor: Int
    private val reviewCountColor: Int
    private val deckNameDefaultColor: Int
    private val deckNameDynColor: Int
    private val selectedStrokeWidth: Int = 2.dp.toPx(context)
    private val selectedStrokeColor: Int

    /** The width of the expander chevron icon (kept for [DeckHierarchyLinesDecoration]). */
    val expanderWidth = 48.dp.toPx(context)

    /** Visual offset applied to non-root expanders without moving the deck name. */
    val nestedExpanderOffset = 2.dp.toPx(context).toFloat()

    /**
     * Flag to indicate if the activity has a background set. If true the adapter dims the cards so
     * the background can be seen.
     */
    var activityHasBackground: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    class ViewHolder(
        val binding: ItemDeckGridBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    /**
     * Set new data in the adapter. The second parameter is kept for compatibility with callers of the
     * previous tree list; the grid no longer uses it.
     */
    fun submit(
        data: List<DisplayDeckNode>,
        @Suppress("UNUSED_PARAMETER") hasSubDecks: Boolean,
    ) {
        submitList(data)
    }

    /**
     * Update the current selected deck so the adapter shows the proper highlight.
     * Calls [notifyDataSetChanged] through [submitList].
     */
    fun updateSelectedDeck(deckId: DeckId) {
        submitList(
            this.currentList.map { it.withUpdatedDeckId(deckId) },
        )
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ViewHolder = ViewHolder(ItemDeckGridBinding.inflate(layoutInflater, parent, false))

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int,
    ) {
        val binding = holder.binding
        val node = getItem(position)
        val context = binding.root.context

        // Fixed icons: folders always look like folders, leaf decks always look like a deck/file.
        binding.deckIcon.setImageResource(
            if (node.isFolder) R.drawable.ic_deck_folder else R.drawable.ic_baseline_description_24,
        )
        binding.deckIcon.contentDescription =
            if (node.isFolder) {
                context.getString(R.string.deck_picker_folder_icon_description, node.lastDeckNameComponent)
            } else {
                context.getString(R.string.deck_picker_deck_icon_description, node.lastDeckNameComponent)
            }
        binding.deckArrow.isVisible = node.isFolder

        // Deck name and colour. Filtered decks have their own colour
        binding.deckName.text = node.lastDeckNameComponent
        binding.deckName.setTextColor(if (node.filtered) deckNameDynColor else deckNameDefaultColor)

        // Card counts and their colours
        binding.deckNew.text = node.newCount.toString()
        binding.deckNew.setTextColor(if (node.newCount == 0) zeroCountColor else newCountColor)
        binding.deckLearn.text = node.lrnCount.toString()
        binding.deckLearn.setTextColor(if (node.lrnCount == 0) zeroCountColor else learnCountColor)
        binding.deckReview.text = node.revCount.toString()
        binding.deckReview.setTextColor(if (node.revCount == 0) zeroCountColor else reviewCountColor)

        // Highlight the current deck with a border instead of a full row background
        if (node.isSelected) {
            binding.deckCard.strokeWidth = selectedStrokeWidth
            binding.deckCard.strokeColor = selectedStrokeColor
            binding.deckCard.alpha = if (activityHasBackground) SELECTED_DECK_ALPHA_AGAINST_BACKGROUND else 1f
        } else {
            binding.deckCard.strokeWidth = 0
            binding.deckCard.alpha = 1f
        }

        binding.deckCard.setOnClickListener {
            if (node.isFolder) {
                onFolderSelected(node.fullDeckName)
            } else {
                onDeckSelected(node.did)
            }
        }
        binding.deckCard.setOnLongClickListener {
            onDeckContextRequested(node.did)
            true
        }
        binding.countsLayout.setOnClickListener {
            if (node.isFolder) {
                onFolderSelected(node.fullDeckName)
            } else {
                onDeckCountsSelected(node.did)
            }
        }

        // Right click listener for right click context menus
        binding.deckCard.setOnGenericMotionListener { _, motionEvent ->
            if (motionEvent.action == android.view.MotionEvent.ACTION_BUTTON_PRESS &&
                motionEvent.buttonState and android.view.MotionEvent.BUTTON_SECONDARY != 0
            ) {
                onDeckRightClick(node.did, motionEvent.x, motionEvent.y)
                true
            } else {
                false
            }
        }
    }

    companion object {
        // Make the selected deck roughly half transparent if there is a background
        private const val SELECTED_DECK_ALPHA_AGAINST_BACKGROUND = 0.45f
    }

    init {
        // Get the colors from the theme attributes
        val attrs =
            intArrayOf(
                R.attr.zeroCountColor,
                R.attr.newCountColor,
                R.attr.learnCountColor,
                R.attr.reviewCountColor,
                android.R.attr.textColor,
                R.attr.dynDeckColor,
                androidx.appcompat.R.attr.colorPrimary,
            )
        val ta = context.obtainStyledAttributes(attrs)
        zeroCountColor = ta.getColor(0, context.getColor(R.color.black))
        newCountColor = ta.getColor(1, context.getColor(R.color.black))
        learnCountColor = ta.getColor(2, context.getColor(R.color.black))
        reviewCountColor = ta.getColor(3, context.getColor(R.color.black))
        deckNameDefaultColor = ta.getColor(4, context.getColor(R.color.black))
        deckNameDynColor = ta.getColor(5, context.getColor(CommonR.color.material_blue_A700))
        selectedStrokeColor = ta.getColor(6, context.getColor(CommonR.color.material_blue_A700))
        ta.recycle()
    }
}

private val deckNodeDiffCallback =
    object : DiffUtil.ItemCallback<DisplayDeckNode>() {
        override fun areItemsTheSame(
            oldItem: DisplayDeckNode,
            newItem: DisplayDeckNode,
        ): Boolean = oldItem.did == newItem.did

        override fun areContentsTheSame(
            oldItem: DisplayDeckNode,
            newItem: DisplayDeckNode,
        ): Boolean = oldItem == newItem
    }
