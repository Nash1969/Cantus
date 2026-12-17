package com.cantus.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavTest {

    private fun nav(tab: Tab = Tab.HOME) = AppNav().apply { home = Tab.HOME; this.tab = tab }

    // ---- The reported bug: Albums → album → Back ----

    @Test fun albumFromAlbumsReturnsToTheSameDiscographyPage() {
        val n = nav(Tab.DISCOGRAPHY)
        val rootKey = n.stateKey()                 // Discography's own saved state (it remembers "Albums")
        n.open(Route.AlbumPage("album:pokkiri"))
        assertEquals("album page has its own state", true, n.stateKey() != rootKey)
        assertTrue(n.back())
        assertNull(n.top)
        assertEquals(Tab.DISCOGRAPHY, n.tab)
        assertEquals("same saved state comes back (Albums stays selected)", rootKey, n.stateKey())
    }

    @Test fun closedPagesLetGoOfTheirState() {
        val n = nav(Tab.DISCOGRAPHY)
        val forgotten = ArrayList<String>()
        n.onForget = { forgotten += it }
        n.open(Route.AlbumPage("a"))
        val key = n.stateKey()
        n.back()
        assertEquals(listOf(key), forgotten)
    }

    // ---- Return to where you came from ----

    @Test fun artistThenAlbumThenBackTwice() {
        val n = nav(Tab.DISCOGRAPHY)
        n.open(Route.ArtistPage("ar"))
        n.open(Route.AlbumPage("al"))
        n.back(); assertEquals(Route.ArtistPage("ar"), n.top)
        n.back(); assertNull(n.top)
        assertEquals(Tab.DISCOGRAPHY, n.tab)
    }

    @Test fun goToAlbumFromHomeStaysInHome() {
        val n = nav(Tab.HOME)
        n.open(Route.AlbumPage("al"))       // "Go to album" from a song's options
        assertEquals(Tab.HOME, n.tab)       // the selected tab doesn't jump to Discography
        n.back()
        assertEquals(Tab.HOME, n.tab); assertNull(n.top)
    }

    @Test fun searchResultBackReturnsToSearch() {
        val n = nav(Tab.LIBRARY)
        n.open(Route.Search)
        n.open(Route.AlbumPage("al"))
        n.back()
        assertEquals(Route.Search, n.top)
    }

    @Test fun fromNowPlayingBackReturnsToNowPlaying() {
        val n = nav(Tab.HOME)
        n.showPlayer = true
        n.open(Route.ArtistPage("ar"))      // Now Playing menu → Go to artist
        assertFalse(n.showPlayer)
        n.open(Route.AlbumPage("al"))
        n.back(); assertEquals(Route.ArtistPage("ar"), n.top); assertFalse(n.showPlayer)
        n.back(); assertNull(n.top); assertTrue("back to the full player", n.showPlayer)
        n.back(); assertFalse(n.showPlayer)
    }

    // ---- Back closes the top-most thing first, one at a time ----

    @Test fun backPriority() {
        val n = nav(Tab.DISCOGRAPHY)
        n.open(Route.AlbumPage("al"))
        n.showPlayer = true
        n.sheet = Sheet.SleepTimer
        n.artPicker = null
        n.back(); assertNull(n.sheet); assertTrue(n.showPlayer); assertEquals(Route.AlbumPage("al"), n.top)
        n.back(); assertFalse(n.showPlayer); assertEquals(Route.AlbumPage("al"), n.top)
        n.back(); assertNull(n.top)
    }

    @Test fun rootBackGoesToStartTabThenLeaves() {
        val n = nav(Tab.LIBRARY)
        assertTrue(n.back()); assertEquals(Tab.HOME, n.tab)
        assertFalse("nothing left: Cantus goes to the background (music keeps playing)", n.back())
    }

    // ---- Rapid taps, missing pages, tab taps ----

    @Test fun doubleTapDoesNotOpenTwice() {
        val n = nav(Tab.DISCOGRAPHY)
        n.open(Route.AlbumPage("al")); n.open(Route.AlbumPage("al"))
        n.back()
        assertNull(n.top)
    }

    @Test fun missingPageClosesOnlyItself() {
        val n = nav(Tab.DISCOGRAPHY)
        n.open(Route.ArtistPage("ar")); n.open(Route.AlbumPage("gone"))
        n.closeMissing(Route.AlbumPage("gone"))
        n.closeMissing(Route.AlbumPage("gone")) // a second call (recomposition) must not close the artist too
        assertEquals(Route.ArtistPage("ar"), n.top)
    }

    @Test fun tappingTheCurrentTabGoesToItsFirstPage() {
        val n = nav(Tab.DISCOGRAPHY)
        n.open(Route.ArtistPage("ar")); n.open(Route.AlbumPage("al"))
        n.selectTab(Tab.DISCOGRAPHY)
        assertNull(n.top)
    }

    @Test fun switchingTabsKeepsEachTabsPages() {
        val n = nav(Tab.DISCOGRAPHY)
        n.open(Route.AlbumPage("al"))
        n.selectTab(Tab.HOME); assertNull(n.top)
        n.selectTab(Tab.DISCOGRAPHY); assertEquals(Route.AlbumPage("al"), n.top)
    }

    // ---- Rotation / theme change / Android closing Cantus ----

    @Test fun saveAndRestore() {
        val n = nav(Tab.DISCOGRAPHY)
        n.showPlayer = true
        n.open(Route.ArtistPage("ar"))
        n.open(Route.AlbumPage("al"))
        val key = n.stateKey()
        val m = AppNav().apply { restore(n.save()) }
        assertEquals(Tab.DISCOGRAPHY, m.tab)
        assertEquals(Route.AlbumPage("al"), m.top)
        assertEquals("saved page state is found again", key, m.stateKey())
        m.back(); m.back()
        assertTrue("still returns to Now Playing", m.showPlayer)
    }

    @Test fun everyRouteSurvivesSaving() {
        val all = listOf(
            Route.Search, Route.PlaylistPage(PlaylistKind.USER, 42), Route.PlaylistPage(PlaylistKind.GEMS), Route.ArtistPage("name:x"),
            Route.AlbumPage("album:3 moonu"), Route.FolderPage("/storage/emulated/0/Music"), Route.SongDetails(7), Route.SourceHealth,
            Route.HiddenFolders, Route.Duplicates, Route.Compare("k"), Route.Stats, Route.Equalizer, Route.PlayerSettings,
            Route.Appearance, Route.DataBackup, Route.Settings, Route.MusicFolders, Route.About, Route.Licences, Route.Help,
            Route.SourceHealth, Route.Navigation,
        )
        for (r in all) assertEquals(r, RouteCodec.decode(RouteCodec.encode(r)))
        assertNull(RouteCodec.decode("Nonsense"))
    }
}
