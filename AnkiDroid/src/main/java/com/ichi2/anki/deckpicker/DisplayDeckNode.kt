/*
 *  Copyright (c) 2025 Gautam Bhetanabhotla <gautamarcturus@gmail.com>
 *
 *  This program is free software; you can redistribute it and/or modify it under
 *  the terms of the GNU General Public License as published by the Free Software
 *  Foundation; either version 3 of the License, or (at your option) any later
 *  version.
 *
 *  This program is distributed in the hope that it will be useful, but WITHOUT ANY
 *  WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 *  PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License along with
 *  this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.ichi2.anki.deckpicker

import androidx.annotation.VisibleForTesting
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.libanki.utils.append

/**
 * An immutable variant of a [DeckNode]. Instantiated right before
 * we want to display it. The list being submitted to the [ListViewAdapter]
 * is a list of [DisplayDeckNode]s. This class only contains the information
 * needed to display it on the screen, hence no data of a node's children and parent.
 */
@ConsistentCopyVisibility
data class DisplayDeckNode private constructor(
    val did: DeckId,
    val fullDeckName: String,
    val lastDeckNameComponent: String,
    val collapsed: Boolean,
    val canCollapse: Boolean,
    val depth: Int,
    val filtered: Boolean,
    val newCount: Int,
    val lrnCount: Int,
    val revCount: Int,
    val isSelected: Boolean,
    /** True when this deck has at least one subdeck, so the UI shows it as a folder. */
    val isFolder: Boolean = false,
    /** Number of direct subdecks (only used to describe folders). */
    val childCount: Int = 0,
) {
    // DeckNode is mutable, so use a lateinit var so '==' doesn't include it in the comparison
    lateinit var deckNode: DeckNode

    fun withUpdatedDeckId(deckId: DeckId): DisplayDeckNode =
        this.copy(isSelected = this.did == deckId).also { updated ->
            updated.deckNode = this.deckNode
        }

    companion object {
        fun from(
            node: DeckNode,
            matchesSearchOrChild: Boolean,
            selectedDeckId: DeckId,
            /** Depth used for display. Folder browsing always renders a single level, hence 0. */
            displayDepth: Int = node.depth,
        ): DisplayDeckNode {
            val children = node.children
            return DisplayDeckNode(
                did = node.did,
                fullDeckName = node.fullDeckName,
                lastDeckNameComponent = node.lastDeckNameComponent,
                collapsed = node.collapsed,
                canCollapse = children.any() && matchesSearchOrChild,
                depth = displayDepth,
                filtered = node.filtered,
                newCount = node.newCount,
                lrnCount = node.lrnCount,
                revCount = node.revCount,
                isSelected = node.did == selectedDeckId,
                isFolder = children.isNotEmpty(),
                childCount = children.size,
            ).apply {
                this.deckNode = node
            }
        }
    }
}

/** Convert the tree into a flat list of [DisplayDeckNode]s, where matching decks and the children/parents
 * are included. Decks inside collapsed decks are not considered. */
fun DeckNode.filterAndFlattenDisplay(
    filter: DeckFilters,
    selectedDeckId: DeckId,
): List<DisplayDeckNode> {
    val list = mutableListOf<DisplayDeckNode>()
    filterAndFlattenDisplayInner(filter, list, parentMatched = false, selectedDeckId)
    return list
}

private fun DeckNode.filterAndFlattenDisplayInner(
    filter: DeckFilters,
    list: MutableList<DisplayDeckNode>,
    parentMatched: Boolean,
    selectedDeckId: DeckId,
) {
    if (!isSyntheticDeck && (filter.accept(fullDeckName) || parentMatched)) {
        this.addVisibleToList(list, matchesSearchOrChild = true, selectedDeckId)
        return
    }

    // When searching, ignore collapsed state and always search children
    val searching = filter.isActive()
    if (collapsed && !searching) {
        return
    }

    if (!isSyntheticDeck) {
        list.append(
            DisplayDeckNode.from(
                this,
                matchesSearchOrChild = false,
                selectedDeckId = selectedDeckId,
            ),
        )
    }
    val startingLen = list.size
    for (child in children) {
        child.filterAndFlattenDisplayInner(filter, list, parentMatched = false, selectedDeckId)
    }
    if (!isSyntheticDeck && startingLen == list.size) {
        // we don't include ourselves if no children matched
        list.removeAt(list.lastIndex)
    }
}

private fun DeckNode.addVisibleToList(
    list: MutableList<DisplayDeckNode>,
    matchesSearchOrChild: Boolean,
    selectedDeckId: DeckId,
) {
    list.append(DisplayDeckNode.from(this, matchesSearchOrChild, selectedDeckId))
    if (!collapsed) {
        for (child in children) {
            child.addVisibleToList(list, matchesSearchOrChild, selectedDeckId)
        }
    }
}

@VisibleForTesting
fun DeckNode.addVisibleToList(list: MutableList<DeckNode>) {
    list.append(this)
    if (!collapsed) {
        for (child in children) {
            child.addVisibleToList(list)
        }
    }
}

/**
 * Folder-style browsing: return the direct children of [folderPath] (the root when null), one level
 * at a time. Searching still traverses the whole tree so that search results are never hidden inside
 * a folder.
 */
fun DeckNode.flattenFolderLevel(
    folderPath: String?,
    filter: DeckFilters,
    selectedDeckId: DeckId,
): List<DisplayDeckNode> {
    if (filter.isActive()) {
        return filterAndFlattenDisplay(filter, selectedDeckId)
    }
    val parent = folderPath?.let { findByFullName(it) } ?: this
    return parent.children
        .filter { !it.isSyntheticDeck }
        .map { DisplayDeckNode.from(it, matchesSearchOrChild = false, selectedDeckId = selectedDeckId, displayDepth = 0) }
        .sortedWith(deckListingComparator)
}

/** Find a node by its fully qualified deck name, e.g. `数学::数学思想方法`. */
fun DeckNode.findByFullName(fullDeckName: String): DeckNode? {
    if (this.fullDeckName == fullDeckName) return this
    for (child in children) {
        child.findByFullName(fullDeckName)?.let { return it }
    }
    return null
}

/**
 * Folders first, then a natural (numeric aware) ordering of the deck name so that
 * `8-方程`, `9-数列`, `10-化归法2`, `11-图标法` sort as 8, 9, 10, 11 instead of 10, 11, 8, 9.
 * Only the display order changes; the stored deck name is untouched.
 */
val deckListingComparator: Comparator<DisplayDeckNode> =
    compareByDescending<DisplayDeckNode> { it.isFolder }
        .thenComparator { a, b -> naturalCompare(a.lastDeckNameComponent, b.lastDeckNameComponent) }

/** Compare two strings so that digit runs are compared by value, not lexicographically. */
fun naturalCompare(
    a: String,
    b: String,
): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca in '0'..'9' && cb in '0'..'9') {
            val startA = i
            val startB = j
            while (i < a.length && a[i] in '0'..'9') i++
            while (j < b.length && b[j] in '0'..'9') j++
            val numA = a.substring(startA, i).trimStart('0')
            val numB = b.substring(startB, j).trimStart('0')
            val cmp = if (numA.length != numB.length) numA.length - numB.length else numA.compareTo(numB)
            if (cmp != 0) return cmp
        } else {
            if (ca != cb) {
                val folded = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (folded != 0) return folded
                return ca.compareTo(cb)
            }
            i++
            j++
        }
    }
    return (a.length - i) - (b.length - j)
}
