// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Fork: the rules of names and searches must stay those of 白い熊 書類管理 (SkTagNames.kt). */
public class TagNamesTest {
    private static final List<TagNames.Tag> LIST = TagNames.parseList(
            "* 文化\n- 相撲 :: Sumō sumo\n- cars\n** 学問\n+ 歴史 :: history\n- 相撲 :: twice\n");
    private static final String BOOK = "Sumo basics (Smith) -- [227] (2018~2020) 相撲 dogs_ficek.pdf";

    private static boolean finds(String query, String name) {
        return TagNames.Query.parse(query, false, LIST).matches(name);
    }

    private static boolean regex(String query, String name) {
        return TagNames.Query.parse(query, true, LIST).matches(name);
    }

    @Test
    public void nameIsTakenApart() {
        TagNames.Name n = new TagNames.Name(BOOK);
        assertEquals("Sumo basics (Smith)", n.base);
        assertEquals(Arrays.asList("[227]", "(2018~2020)", "相撲", "dogs_ficek"), n.tags);
        assertEquals(".pdf", n.extension);
        assertEquals(".tar.gz", new TagNames.Name("a.tar.gz").extension);
        assertEquals("", new TagNames.Name("tool v1.2").extension);
        assertEquals(Collections.singletonList("b"), new TagNames.Name("x -- a -- b.txt").tags);
    }

    @Test
    public void listIsRead() {
        assertEquals(3, LIST.size());
        assertEquals("文化", LIST.get(0).group);
        assertEquals("学問", LIST.get(2).group);
        assertEquals(Arrays.asList("Sumō", "sumo"), LIST.get(0).also);
    }

    @Test
    public void examplesOfTheInfo() {
        assertTrue(finds("sumo -- 相撲", BOOK));
        assertTrue(finds("-- [227]", BOOK));
        assertFalse(finds("-- [22]", BOOK));
        assertTrue(finds("-- 2019", BOOK));
        assertFalse(finds("-- 2021", BOOK));
        assertFalse(finds("-- 相撲 歴史", BOOK));
        assertTrue(finds("-- 相撲|歴史", BOOK));
        assertTrue(finds("-- 相撲 -歴史", BOOK));
        assertFalse(finds("-- -相撲", BOOK));
        assertTrue(finds("--", BOOK));
        assertFalse(finds("--", "plain.pdf"));
    }

    @Test
    public void otherWordsSubTagsAndMarks() {
        assertTrue(finds("-- sumo", BOOK));
        assertTrue(finds("-- SUMŌ", BOOK));
        assertTrue(finds("-- dogs", BOOK));
        assertFalse(finds("-- dog", BOOK));
        assertTrue(finds("sumo", "Sumō.txt"));
        assertFalse("Kana marks count", finds("は", "ば.txt"));
        assertTrue(finds("[227]", BOOK));
    }

    @Test
    public void regularExpressions() {
        assertTrue(regex("\\.PDF$", BOOK));
        assertTrue(regex("\\[227\\]", BOOK));
        assertFalse(regex("^IMG_2026", BOOK));
        TagNames.Query broken = TagNames.Query.parse("(", true, LIST);
        assertNotNull(broken.error);
        assertFalse(broken.matches(BOOK));
    }

    @Test
    public void typing() {
        assertEquals("sumo -- ", TagNames.Typing.withDivider("sumo "));
        assertEquals("-- ", TagNames.Typing.withDivider(""));
        assertEquals("sumo", TagNames.Typing.toName("sumo -- 相"));
        assertEquals("相", TagNames.Typing.word("sumo -- 相"));
        assertEquals("b", TagNames.Typing.word("-- a|b"));
        assertEquals("sumo -- 相撲 ", TagNames.Typing.complete("sumo -- 相", "相撲"));
        assertEquals("sumo -- 相撲 ", TagNames.Typing.complete("sumo --", "相撲"));
        assertEquals("a -- [7] 歴史 ", TagNames.Typing.toggle("a -- [7]", "歴史", LIST));
        assertEquals("a -- [7] ", TagNames.Typing.toggle("a -- [7] history", "歴史", LIST));
        assertEquals("-- ", TagNames.Typing.toggle("-- 歴史 ", "歴史", LIST));
        assertEquals(-1, TagNames.Typing.tagsFrom("a--b"));
        assertEquals(1, TagNames.Typing.tagsFrom("a -- b"));
    }

    @Test
    public void countsAndOffers() {
        TagNames.Counts c = new TagNames.Counts();
        c.add(new TagNames.Name(BOOK));
        c.add(new TagNames.Name("b -- 歴史 dogs_a dogs_b.pdf"));
        c.add(new TagNames.Name("c.pdf"));
        assertEquals(2, c.of("dogs"));
        assertEquals(1, c.of("[227]"));
        assertEquals(1, c.untagged);
        assertEquals("dogs", TagNames.Counts.sorted(c.words).get(0));
        assertEquals("dogs", TagNames.offers("-- ", c, LIST, 24).get(0));
        assertTrue(TagNames.offers("-- 22", c, LIST, 24).contains("[227]"));
        assertTrue(TagNames.offers("-- su", c, LIST, 24).contains("相撲"));
        assertFalse(TagNames.offers("-- dogs ", c, LIST, 24).contains("dogs"));
    }
}
