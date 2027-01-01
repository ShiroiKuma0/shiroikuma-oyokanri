// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Fork (白い熊, 2026-12-31): the tags of a file name and the search for them, for the file dialog.
 *
 * <p><b>A port, not a design of our own:</b> the model is 白い熊 書類管理’s {@code skui/SkTagNames.kt},
 * and every sister app reads names by the same rules. A change is made there first. No Android here,
 * so that it is tested on the PC ({@code TagNamesTest}).
 *
 * <p>白い熊 names files {@code Title (Author) -- [codes] (year) tags.ext}: everything after the LAST
 * “ -- ” and before the extension is the tag part.
 * <ul>
 * <li>Tags are separated by spaces; a comma is read as a space. A tag of two words is joined by
 * “-”; “_” is the sign of a sub-tag: {@code dogs_ficek} is found by {@code dogs}.</li>
 * <li>Brackets without a space between them are ONE code: {@code [06][277]} is not {@code [06]}.</li>
 * <li>Years: {@code (2023)}, {@code (2020~2023)}, {@code (2020~)}; older names have {@code (2020-2023)}.</li>
 * <li>Matching ignores case and the marks above Latin letters, never those of Kana.</li>
 * </ul>
 */
public final class TagNames {
    private TagNames() {
    }

    public static final String SEPARATOR = " -- ";

    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern BREAKS = Pattern.compile("[\\s,、\u3000]+");
    private static final String NARROW = "/\\:*?\"<>|";
    private static final String WIDE = "／＼：＊？＂＜＞｜";

    /** One tag is one word: what is inside it is joined by “-”. */
    @NonNull
    public static String clean(@NonNull String tag) {
        StringBuilder sb = new StringBuilder(tag.length());
        for (int i = 0; i < tag.length(); i++) {
            char c = tag.charAt(i);
            int at = NARROW.indexOf(c);
            sb.append(Character.isISOControl(c) ? ' ' : at >= 0 ? WIDE.charAt(at) : c);
        }
        String s = SPACES.matcher(sb).replaceAll(" ").replace(SEPARATOR, " – ").trim();
        int dots = 0;
        while (dots < s.length() && s.charAt(dots) == '.') dots++;
        return s.substring(dots).replace(' ', '-').replace(",", "");
    }

    /** Lower case and without the marks above Latin letters, so that “sumo” finds “Sumō”. */
    @NonNull
    public static String fold(@NonNull String text) {
        boolean plain = true;
        for (int i = 0; i < text.length() && plain; i++) plain = text.charAt(i) < '\u0080';
        if (plain) return text.toLowerCase(Locale.ROOT);
        String apart = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(apart.length());
        for (int i = 0; i < apart.length(); i++) {
            char c = apart.charAt(i);
            if (c < '\u0300' || c > '\u036F') sb.append(c);
        }
        return Normalizer.normalize(sb, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    public static boolean isCode(@NonNull String tag) {
        return tag.startsWith("[");
    }

    public static boolean isYear(@NonNull String tag) {
        return Years.ofTag(tag) != null;
    }

    /** The tag itself and what stands before each “_” of it: a_b_c gives a_b_c, a_b, a. */
    @NonNull
    static List<String> heads(@NonNull String tag) {
        List<String> heads = new ArrayList<>();
        heads.add(tag);
        int end = tag.lastIndexOf('_');
        while (end > 0) {
            heads.add(tag.substring(0, end));
            end = tag.lastIndexOf('_', end - 1);
        }
        return heads;
    }

    /** Whether the tag {@code folded} is {@code form}, or a sub-tag of it. */
    static boolean fits(@NonNull String folded, @NonNull String form) {
        return folded.equals(form) || (folded.length() > form.length() && folded.startsWith(form)
                && folded.charAt(form.length()) == '_');
    }

    @NonNull
    private static List<String> words(@NonNull String text) {
        List<String> out = new ArrayList<>();
        for (String s : BREAKS.split(text)) if (!s.isEmpty()) out.add(s);
        return out;
    }

    /** A year, or a span of years; an open end is the least or the greatest number. */
    static final class Years {
        private static final Pattern SPAN = Pattern.compile("(\\d{4})?(?:\\s*([~\\-–〜～])\\s*(\\d{4})?)?");
        final int from;
        final int to;

        private Years(int from, int to) {
            this.from = from;
            this.to = to;
        }

        boolean overlaps(@NonNull Years other) {
            return from <= other.to && other.from <= to;
        }

        /** A tag of a name: (2023), (2020~2023), (2020-2023), (2020~). */
        @Nullable
        static Years ofTag(@NonNull String tag) {
            return tag.length() > 2 && tag.startsWith("(") && tag.endsWith(")")
                    ? of(tag.substring(1, tag.length() - 1)) : null;
        }

        /** A term of a query: as a tag, or bare — 2019, 2019~2022, 2019~. */
        @Nullable
        static Years ofTerm(@NonNull String term) {
            Years y = ofTag(term);
            return y != null ? y : of(term);
        }

        @Nullable
        private static Years of(@NonNull String text) {
            Matcher m = SPAN.matcher(text);
            if (!m.matches()) return null;
            String first = m.group(1), sign = m.group(2), last = m.group(3);
            if (first == null && last == null) return null;
            if (sign == null) return new Years(Integer.parseInt(first), Integer.parseInt(first));
            int from = first == null ? Integer.MIN_VALUE : Integer.parseInt(first);
            int to = last == null ? Integer.MAX_VALUE : Integer.parseInt(last);
            return from <= to ? new Years(from, to) : null;
        }
    }

    /** A file name taken apart — what stands before “ -- ”, the tags, the extension — and what the search needs of it. */
    public static final class Name {
        @NonNull
        public final String name;
        @NonNull
        public final String base;
        @NonNull
        public final List<String> tags;
        @NonNull
        public final String extension;
        @Nullable
        private List<String> mFoldedTags;
        @Nullable
        private String mFoldedBase;

        public Name(@NonNull String name) {
            this.name = name;
            int dot = extensionStart(name);
            String stem = name.substring(0, dot);
            extension = name.substring(dot);
            int at = stem.lastIndexOf(SEPARATOR);
            base = at < 0 ? stem : stem.substring(0, at);
            tags = at < 0 ? Collections.emptyList() : words(stem.substring(at + SEPARATOR.length()));
        }

        /** Whether the name has this tag (folded), or a sub-tag of it. */
        public boolean hasTag(@NonNull String form) {
            for (String t : foldedTags()) if (fits(t, form)) return true;
            return false;
        }

        @NonNull
        private List<String> foldedTags() {
            if (mFoldedTags == null) {
                mFoldedTags = new ArrayList<>(tags.size());
                for (String t : tags) mFoldedTags.add(fold(t));
            }
            return mFoldedTags;
        }

        @NonNull
        private String foldedBase() {
            if (mFoldedBase == null) mFoldedBase = fold(base);
            return mFoldedBase;
        }

        // At the last dot, when what follows is a short run of letters and digits with a letter in
        // it — “v1.2” at the end of a name is none. “.tar.gz” and its kin count as one.
        private static int extensionStart(@NonNull String name) {
            int dot = name.lastIndexOf('.');
            if (dot <= 0 || !isExtension(name, dot)) return name.length();
            int before = name.lastIndexOf('.', dot - 1);
            return before > 0 && dot - before == 4 && name.regionMatches(true, before, ".tar", 0, 4) ? before : dot;
        }

        private static boolean isExtension(@NonNull String name, int dot) {
            int length = name.length() - dot - 1;
            if (length < 1 || length > 8) return false;
            boolean letter = false;
            for (int i = dot + 1; i < name.length(); i++) {
                char c = name.charAt(i);
                if (!Character.isLetterOrDigit(c)) return false;
                letter |= Character.isLetter(c);
            }
            return letter;
        }
    }

    /** One tag of the list: the form written into names, and the other words that find it. */
    public static final class Tag {
        @NonNull
        public final String name;
        @NonNull
        public final List<String> also;
        @NonNull
        public final String group;

        Tag(@NonNull String name, @NonNull List<String> also, @NonNull String group) {
            this.name = name;
            this.also = also;
            this.group = group;
        }
    }

    /**
     * The tag list, an Org file: {@code * Subjects}, {@code - 相撲 :: Sumō sumo}. The first word of an
     * item is what is written into names; the words after “::” also find it. A headline groups.
     */
    @NonNull
    public static List<Tag> parseList(@NonNull String text) {
        String group = "";
        List<Tag> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String raw : text.split("\r\n|\n|\r")) {
            String line = raw.trim();
            if (line.startsWith("* ") || line.startsWith("** ")) {
                int stars = 0;
                while (stars < line.length() && line.charAt(stars) == '*') stars++;
                group = line.substring(stars).trim();
            } else if (line.startsWith("- ") || line.startsWith("+ ")) {
                String item = line.substring(2).trim();
                int at = item.indexOf("::");
                String name = clean((at < 0 ? item : item.substring(0, at)).trim());
                if (!name.isEmpty() && seen.add(name)) {
                    out.add(new Tag(name, at < 0 ? Collections.emptyList() : words(item.substring(at + 2)), group));
                }
            }
        }
        return out;
    }

    /** Every folded form that means the same as {@code term}: itself, and its tag's other words. */
    @NonNull
    static Set<String> forms(@NonNull List<Tag> list, @NonNull String term) {
        String folded = fold(term);
        Set<String> forms = new LinkedHashSet<>();
        forms.add(folded);
        for (Tag tag : list) {
            List<String> all = new ArrayList<>();
            all.add(fold(tag.name));
            for (String a : tag.also) all.add(fold(a));
            if (all.contains(folded)) forms.addAll(all);
        }
        return forms;
    }

    /**
     * A search as it is typed, written like a name: {@code sumo -- [227] 2019 相撲}. What stands before
     * “ -- ” must be part of the name's part before its “ -- ”; what stands after it is matched
     * against the tags only, each term a whole tag or the head of a tag before “_”. Several terms must
     * all fit; {@code -term} must not; {@code a|b} is either; a year finds every span that holds it;
     * “ -- ” with nothing after it finds everything that is tagged. Without “ -- ” the text is looked
     * for in the whole name; as a regular expression the whole query is one, over the whole name.
     */
    public static final class Query {
        private static final Pattern DIVIDE = Pattern.compile("(?:^|\\s)--(?:\\s|$)");

        private static final class Choice {
            Set<String> forms = Collections.emptySet();
            @Nullable
            Years years;
        }

        private static final class Term {
            boolean excludes;
            final List<Choice> choices = new ArrayList<>();
        }

        @Nullable
        private Pattern mExpression;
        @Nullable
        private String mPlain;
        private String mBase = "";
        private final List<Term> mTerms = new ArrayList<>();
        /** Why nothing can be found: a regular expression that cannot be read. */
        @Nullable
        public String error;

        private Query() {
        }

        /** Where the last “ -- ” of a query stands, with the blanks beside it: {start, end}; null without one. */
        @Nullable
        static int[] divider(@NonNull String query) {
            Matcher m = DIVIDE.matcher(query);
            int[] last = null;
            while (m.find()) last = new int[]{m.start(), m.end()};
            return last;
        }

        @NonNull
        public static Query parse(@NonNull String query, boolean regex, @NonNull List<Tag> list) {
            Query q = new Query();
            if (regex) {
                try {
                    q.mExpression = Pattern.compile(query, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                } catch (PatternSyntaxException e) {
                    q.error = e.getDescription() != null ? e.getDescription() : String.valueOf(e.getMessage());
                }
                return q;
            }
            int[] divide = divider(query);
            if (divide == null) {
                q.mPlain = fold(query);
                return q;
            }
            q.mBase = fold(query.substring(0, divide[0]).trim());
            for (String word : words(query.substring(divide[1]))) {
                if (word.equals("-")) continue;
                Term term = new Term();
                term.excludes = word.startsWith("-");
                for (String c : (term.excludes ? word.substring(1) : word).split("\\|")) {
                    if (!c.isEmpty()) term.choices.add(choice(c, list));
                }
                if (!term.choices.isEmpty()) q.mTerms.add(term);
            }
            return q;
        }

        @NonNull
        private static Choice choice(@NonNull String text, @NonNull List<Tag> list) {
            Choice c = new Choice();
            if (isCode(text)) {
                // A code is a whole tag, and nothing else: “[06]” is not “[06][277]”.
                c.forms = Collections.singleton(fold(text));
                return c;
            }
            c.years = Years.ofTerm(text);
            // A bare number may also be a word tag (“1984”); a year in its parentheses is a year only.
            if (c.years == null || !text.startsWith("(")) c.forms = TagNames.forms(list, text);
            return c;
        }

        public boolean matches(@NonNull String name) {
            if (error != null) return false;
            if (mExpression != null) return mExpression.matcher(name).find();
            if (mPlain != null) return fold(name).contains(mPlain);
            if (!name.contains(SEPARATOR)) return false;
            Name n = new Name(name);
            if (n.tags.isEmpty() || (!mBase.isEmpty() && !n.foldedBase().contains(mBase))) return false;
            for (Term term : mTerms) {
                boolean any = false;
                for (Choice c : term.choices) any |= fits(n, c);
                if (any == term.excludes) return false;
            }
            return true;
        }

        private static boolean fits(@NonNull Name n, @NonNull Choice c) {
            for (String form : c.forms) if (n.hasTag(form)) return true;
            if (c.years != null) {
                for (String t : n.tags) {
                    Years y = Years.ofTag(t);
                    if (y != null && y.overlaps(c.years)) return true;
                }
            }
            return false;
        }
    }

    /** What the tag help of the search field does to the query. */
    public static final class Typing {
        private Typing() {
        }

        /** Where the part that asks for tags begins, its “ -- ” included; -1 without one. */
        public static int tagsFrom(@NonNull String query) {
            int[] d = Query.divider(query);
            return d == null ? -1 : d[0];
        }

        @Nullable
        private static String tagPart(@NonNull String query) {
            int[] d = Query.divider(query);
            return d == null ? null : query.substring(d[1]);
        }

        /** What stands before “ -- ”. */
        @NonNull
        public static String toName(@NonNull String query) {
            int from = tagsFrom(query);
            return from < 0 ? query : query.substring(0, from).trim();
        }

        /** The query with a “ -- ” in it, ready for a tag to be typed. */
        @NonNull
        public static String withDivider(@NonNull String query) {
            if (Query.divider(query) != null) return query;
            String t = trimEnd(query);
            return t.trim().isEmpty() ? "-- " : t + SEPARATOR;
        }

        @NonNull
        private static String trimEnd(@NonNull String s) {
            int end = s.length();
            while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) end--;
            return s.substring(0, end);
        }

        /** The word at the end of the tag part that is still being typed; empty after a blank. */
        @NonNull
        public static String word(@NonNull String query) {
            String part = tagPart(query);
            if (part == null) return "";
            int at = -1;
            for (char c : new char[]{' ', '\t', ',', '、', '\u3000'}) at = Math.max(at, part.lastIndexOf(c));
            String w = part.substring(at + 1);
            if (w.startsWith("-")) w = w.substring(1);
            return w.substring(w.lastIndexOf('|') + 1);
        }

        /** The word that is being typed replaced by the whole {@code tag}, and a blank after it. */
        @NonNull
        public static String complete(@NonNull String query, @NonNull String tag) {
            String q = withDivider(query);
            q = q.substring(0, q.length() - word(q).length());
            return (q.endsWith("--") ? q + " " : q) + tag + " ";
        }

        @NonNull
        public static List<String> terms(@NonNull String query) {
            String part = tagPart(query);
            List<String> out = new ArrayList<>();
            if (part != null) for (String w : words(part)) if (!w.equals("-")) out.add(w);
            return out;
        }

        /** The terms, without “-” and “|”, that stand for {@code tag}: itself or a word of the list. */
        @NonNull
        public static List<String> termsOf(@NonNull String query, @NonNull String tag, @NonNull List<Tag> list) {
            String folded = fold(tag);
            List<String> out = new ArrayList<>();
            for (String term : terms(query)) {
                if (term.startsWith("-") || term.indexOf('|') >= 0) continue;
                if (isCode(term) ? fold(term).equals(folded) : forms(list, term).contains(folded)) out.add(term);
            }
            return out;
        }

        /** {@code tag} added to the search, or taken out of it. */
        @NonNull
        public static String toggle(@NonNull String query, @NonNull String tag, @NonNull List<Tag> list) {
            List<String> had = termsOf(query, tag, list);
            if (had.isEmpty()) return trimEnd(withDivider(query)) + " " + tag + " ";
            int from = tagsFrom(query);
            StringBuilder sb = new StringBuilder(query.substring(0, from)).append(from == 0 ? "-- " : SEPARATOR);
            for (String t : terms(query)) if (!had.contains(t)) sb.append(t).append(' ');
            return sb.toString();
        }
    }

    /** Counts of the tags of many names. */
    public static final class Counts {
        public final Map<String, Integer> codes = new LinkedHashMap<>();
        public final Map<String, Integer> years = new LinkedHashMap<>();
        public final Map<String, Integer> words = new LinkedHashMap<>();
        public int untagged;

        /** A sub-tag is counted for what stands before its “_” too; each word once for a name. */
        public void add(@NonNull Name name) {
            if (name.tags.isEmpty()) {
                untagged++;
                return;
            }
            Set<String> here = new LinkedHashSet<>();
            for (String tag : new LinkedHashSet<>(name.tags)) {
                if (isCode(tag)) count(codes, tag);
                else if (isYear(tag)) count(years, tag);
                else here.addAll(heads(tag));
            }
            for (String w : here) count(words, w);
        }

        private static void count(@NonNull Map<String, Integer> counts, @NonNull String tag) {
            Integer n = counts.get(tag);
            counts.put(tag, n == null ? 1 : n + 1);
        }

        @NonNull
        public Counts copy() {
            Counts c = new Counts();
            c.codes.putAll(codes);
            c.years.putAll(years);
            c.words.putAll(words);
            c.untagged = untagged;
            return c;
        }

        public int of(@NonNull String tag) {
            for (Map<String, Integer> m : Arrays.asList(words, codes, years)) {
                Integer n = m.get(tag);
                if (n != null) return n;
            }
            return 0;
        }

        /** The most used first; of equally used ones the earlier in the alphabet. */
        @NonNull
        public static List<String> sorted(@NonNull Map<String, Integer> counts) {
            List<String> out = new ArrayList<>(counts.keySet());
            Collections.sort(out, (a, b) -> {
                int c = Integer.compare(counts.get(b), counts.get(a));
                return c != 0 ? c : String.CASE_INSENSITIVE_ORDER.compare(a, b);
            });
            return out;
        }
    }

    /** The tags that begin with the word being typed, the most used first; with nothing typed the most used ones. */
    @NonNull
    public static List<String> offers(@NonNull String query, @NonNull Counts all, @NonNull List<Tag> list, int most) {
        String word = fold(Typing.word(query));
        Set<String> names = new LinkedHashSet<>();
        names.addAll(all.words.keySet());
        names.addAll(all.codes.keySet());
        names.addAll(all.years.keySet());
        Map<String, Tag> byName = new LinkedHashMap<>();
        for (Tag t : list) {
            byName.put(t.name, t);
            if (!word.isEmpty()) names.add(t.name);
        }
        List<String> out = new ArrayList<>();
        for (String n : names) {
            if (word.isEmpty()) {
                if (Typing.termsOf(query, n, list).isEmpty()) out.add(n);
                continue;
            }
            String f = fold(n);
            boolean fits = f.startsWith(word) || ((f.startsWith("[") || f.startsWith("(")) && f.startsWith(word, 1));
            Tag t = byName.get(n);
            if (!fits && t != null) for (String a : t.also) fits |= fold(a).startsWith(word);
            if (fits) out.add(n);
        }
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(all.of(b), all.of(a));
            return c != 0 ? c : String.CASE_INSENSITIVE_ORDER.compare(a, b);
        });
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }
}
