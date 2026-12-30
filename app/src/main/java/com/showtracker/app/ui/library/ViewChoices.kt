package com.showtracker.app.ui.library

import com.showtracker.app.domain.LibraryFilters
import com.showtracker.app.domain.LibraryLayout
import com.showtracker.app.domain.LibrarySort

/** Everything that decides what the library looks like, as [ViewSheet] shows it. */
internal data class ViewChoices(
    val layout: LibraryLayout,
    val sort: LibrarySort,
    val filters: LibraryFilters,
)
