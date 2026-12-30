package com.skullpluggery.casaamp.core.update

import kotlin.test.Test
import kotlin.test.assertEquals

class ReleaseNotesTest {
    private fun plain(vararg parts: NotePart) = listOf(NoteBlock.Paragraph(parts.toList()))

    @Test
    fun readsTheNotesTheReleaseScriptWrites() {
        assertEquals(
            listOf(
                NoteBlock.Heading("New"),
                NoteBlock.Bullet(listOf(NotePart("touch:", bold = true), NotePart(" pull now playing down to leave it"))),
                NoteBlock.Bullet(listOf(NotePart("show a badge"))),
                NoteBlock.Paragraph(listOf(NotePart("Changes since v0.1.0-beta.3."))),
            ),
            noteBlocks("## New\r\n\r\n- **touch:** pull now playing down to leave it\r\n- show a badge\r\n\r\nChanges since v0.1.0-beta.3.\r\n"),
        )
    }

    @Test
    fun linksKeepTheirText() {
        assertEquals(
            plain(NotePart("Full Changelog", bold = true), NotePart(": "), NotePart("https://github.com/a/b/compare/v1...v2")),
            noteBlocks("**Full Changelog**: https://github.com/a/b/compare/v1...v2"),
        )
        assertEquals(plain(NotePart("See "), NotePart("the guide"), NotePart(".")), noteBlocks("See [the guide](https://example.com/x)."))
    }

    @Test
    fun noMarksAreLeft() {
        assertEquals(plain(NotePart("Use "), NotePart("flac", bold = true), NotePart(" or "), NotePart("pcm")), noteBlocks("Use __flac__ or `pcm`"))
        assertEquals(plain(NotePart("see ", bold = true), NotePart("this", bold = true)), noteBlocks("**see [this](https://example.com)**"))
        assertEquals(emptyList(), noteBlocks("<!-- made by a script\nover two lines -->\n\n---\n"))
        assertEquals(listOf(NoteBlock.Heading("Known issues")), noteBlocks("### **Known** issues ###"))
    }

    @Test
    fun nothingIsReadWhereThereIsNoMarkdown() {
        assertEquals(plain(NotePart("2 * 3 * 4, snake_case_name, #1 and [brackets]")), noteBlocks("2 * 3 * 4, snake_case_name, #1 and [brackets]"))
    }
}
