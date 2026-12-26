package com.manageros.ai.deterministic;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides whether a sentence about a person asks for a <b>task</b> (follow-up) or records an <b>observation</b>,
 * or whether that cannot be told safely. It weighs several kinds of evidence instead of one keyword:
 * <ul>
 *   <li>task: assignment wording ("görev verdim", "bir görev oluştur"), follow-up, reminder and
 *       waiting-for-response wording, deadlines, directive verb forms ("hazırlasın", "göndermesi gerekiyor",
 *       "tamamlamalı") and whether the obligation is about a deliverable ("rapor", "doküman");</li>
 *   <li>observation: 3rd-person past-tense statements ("analiz yaptı", "destek oldu"), praise and criticism,
 *       competency and behaviour words ("iletişim becerileri", "daha aktif olmalı", "kendisini geliştirmeli").</li>
 * </ul>
 * An obligation alone is not decisive: "raporu hazırlaması gerekiyor" is a task, while "iletişim becerilerini
 * geliştirmesi gerekiyor" is development feedback. The person is never part of the decision; callers pass text in
 * which names are already aliases.
 */
final class IntentClassifier {

    enum Intent { TASK, OBSERVATION, UNCLEAR }

    record Result(Intent intent, int taskScore, int observationScore, List<String> signals) {
    }

    /** Minimum score and lead one side needs; anything closer is left to the manager. */
    static final int DECISIVE_SCORE = 2;
    static final int DECISIVE_LEAD = 2;

    private static final Pattern ASSIGNMENT = Pattern.compile(
            "\\bgorev(?:i|ini|ler\\p{L}*)?\\s+(?:ver|olustur|ata|ac|tanimla|yaz)\\p{L}*"
                    + "|\\bata(?:dim|dik|yacagim|yin)\\b|\\batiyorum\\b"
                    + "|\\bgorevlendir\\p{L}*|\\bgorev\\s+olarak\\s+ver\\p{L}*|\\bsorumlu\\s+(?:tut|yap)\\p{L}*"
                    + "|\\bassign(?:ed)?\\b|\\b(?:create|add)\\s+a\\s+task\\b|\\bgave\\s+\\S+\\s+a\\s+task\\b");

    private static final Pattern FOLLOW_OR_WAIT = Pattern.compile(
            "\\btakip\\s+(?:et|edil|ede)\\p{L}*|\\btakibe\\s+al\\p{L}*|\\bhatirlat\\p{L}*"
                    + "|\\b(?:donus|donusu|yanit|yaniti|cevap|cevabi|geri\\s+donus\\p{L}*|bilgi|onay\\p{L}*)\\s+bekl\\p{L}*"
                    + "|\\bbekliyoru[mz]\\b|\\bfollow[\\s-]?up\\b|\\bremind\\p{L}*|\\bwaiting\\s+for\\b|\\bawaiting\\b");

    /** Verbs that describe doing a piece of work. */
    private static final String ACTION_STEMS = "hazirla|gonder|tamamla|bitir|yaz|ilet|paylas|guncelle|duzelt|yukle"
            + "|imzala|onayla|incele|planla|ayarla|organize\\s+et|kontrol\\s+et|teslim\\s+et|test\\s+et|gozden\\s+gecir"
            + "|yayinla|olustur|topla|hesapla|cikar|sun|hallet|cozumle|kapat|baslat|degerlendir|sor|ara"
            + "|prepare|send|complete|finish|write|share|update|fix|deliver|review|submit";

    /**
     * A work verb in a directive form: bare imperative ("gönder"), 3rd-person imperative ("hazırlasın"),
     * nominalised obligation ("göndermesi", "tamamlamasını") or necessitative ("tamamlamalı").
     */
    private static final Pattern DIRECTIVE = Pattern.compile("\\b(?:" + ACTION_STEMS + ")"
            + "(?:s[iu]n(?:lar)?|m[ae]s[iu](?:n[iu]n?)?|m[ae]l[iu](?:d[iu]r)?|y?[iu]n(?:iz)?)?\\b");

    /** Things that are produced or delivered (work items), as opposed to skills. */
    private static final Pattern DELIVERABLE = Pattern.compile("\\b(?:rapor|dokuman|belge|dosya|sunum|teklif|sozlesme"
            + "|fatura|beyanname|liste|tablo|plan|butce|test\\s+senaryo|kod|ticket|kayit|form|imza|mail|e-?posta"
            + "|toplanti|islem|gorev|isi\\b|isini\\b|isleri|modul|ozellik|servis|ekran|entegrasyon|surum|versiyon"
            + "|release|deploy|report|document|presentation|proposal|invoice|contract|feature|ticket)\\p{L}*");

    /** Nominalised or necessitative obligation: "hazırlaması gerekiyor", "tamamlamalı", "olmalı", "lazım". */
    private static final Pattern OBLIGATION = Pattern.compile(
            "\\p{L}+m[ae]s[iu](?:n[iu]n?)?\\s+(?:gerek\\p{L}*|lazim|sart)|\\p{L}{2,}m[ae]l[iu](?:d[iu]r)?\\b"
                    + "|\\bgerekiyor\\b|\\bneeds?\\s+to\\b|\\bmust\\b|\\bshould\\b|\\bhas\\s+to\\b");

    /** Skills, behaviour and attitude: what feedback is about. */
    private static final Pattern COMPETENCY = Pattern.compile("\\b(?:beceri|yetkinlik|iletisim|liderlik|proaktif|aktif"
            + "|inisiyatif|ozen|dikkat|titiz|sorumluluk|isbirligi|takim\\s+calisma|ekip\\s+calisma|motivasyon|tutum"
            + "|davranis|yaklasim|katilim|ozguven|empati|zaman\\s+yonetim|problem\\s+cozme|kendini|kendisini"
            + "|teknik\\s+konu|ogrenme|skill|communication|leadership|behavio|attitude|ownership|initiative)\\p{L}*");

    /** "daha aktif olmalı", "daha detaylı çalışması gerekiyor": a behaviour the person should change. */
    private static final Pattern MORE_SOMETHING = Pattern.compile(
            "\\bdaha\\s+\\p{L}+\\s+(?:\\p{L}+m[ae]l[iu]\\b|\\p{L}+m[ae]s[iu]\\s+gerek\\p{L}*|ol(?:mali|masi\\s+gerek)\\p{L}*)"
                    + "|\\bshould\\s+be\\s+more\\b|\\bneeds?\\s+to\\s+be\\s+more\\b");

    /** Self-development verbs ("geliştirmesi gerekiyor"): feedback when about a skill, work when about a product. */
    private static final Pattern DEVELOP = Pattern.compile("\\b(?:gelistir|iyilestir|improve|develop)\\p{L}*");

    /** Praise for finishing on time ("verdiğim görevi zamanında tamamladı"). */
    private static final Pattern ON_TIME = Pattern.compile("\\bzamaninda\\s+(?:tamamla|teslim\\s+et|bitir|yap)\\p{L}*d[iu]\\b"
            + "|\\bon\\s+time\\b");

    /** Common nouns and adverbs that merely end like a past-tense verb. */
    private static final java.util.Set<String> NOT_PAST = java.util.Set.of("toplanti", "kredi", "simdi", "kendi",
            "ithalati", "ihracati", "maliyeti", "hizmeti", "sirketi", "haftaki", "otomasyonu", "durumu", "haydi");

    private static final Pattern CLAUSE = Pattern.compile("[,.;:!?]+");
    private static final Pattern WORD = Pattern.compile("\\p{L}+");

    private IntentClassifier() {
    }

    /**
     * @param folded       accent-folded, lower-case sentence ({@link Text#fold})
     * @param hasDeadline  a due date was found that lies in the future or is introduced by "kadar"
     * @param hasReminder  an explicit reminder request was found
     */
    static Result classify(String folded, boolean hasDeadline, boolean hasReminder) {
        int task = 0;
        int obs = 0;
        List<String> signals = new ArrayList<>();
        String text = folded.replaceAll("\\[|]", " ");

        if (ASSIGNMENT.matcher(text).find()) {
            task += 4;
            signals.add("assignment");
        }
        if (FOLLOW_OR_WAIT.matcher(text).find()) {
            task += 4;
            signals.add("follow-up-or-waiting");
        }
        if (hasReminder) {
            task += 3;
            signals.add("reminder");
        }
        if (hasDeadline) {
            task += 2;
            signals.add("deadline");
        }
        boolean directive = DIRECTIVE.matcher(text).find();
        boolean deliverable = DELIVERABLE.matcher(text).find();
        boolean obligation = OBLIGATION.matcher(text).find();
        boolean competency = COMPETENCY.matcher(text).find();
        boolean moreSomething = MORE_SOMETHING.matcher(text).find();
        boolean develop = DEVELOP.matcher(text).find();
        if (directive) {
            task += 2;
            signals.add("directive-verb");
            if (deliverable) {
                task += 2;
                signals.add("deliverable");
            }
        }
        if (obligation) {
            task += 1;
            signals.add("obligation");
        }

        boolean positive = Text.hasAny(text, Lexicon.POSITIVE) || ON_TIME.matcher(text).find();
        boolean negative = Text.hasAny(text, Lexicon.NEGATIVE);
        if (positive) {
            obs += 2;
            signals.add("praise");
        }
        if (negative) {
            obs += 2;
            signals.add("criticism");
        }
        if (pastPerformance(text)) {
            obs += 2;
            signals.add("past-tense");
        }
        if (competency) {
            obs += 2;
            signals.add("competency");
            if (obligation || develop) {
                obs += 3;
                signals.add("development-feedback");
            }
        }
        if (moreSomething) {
            obs += 3;
            signals.add("behaviour-change");
        }
        if (develop && obligation && !competency && !moreSomething) {
            // "X konusunu geliştirmesi gerekiyor": could be a work item or a skill; give the manager the choice.
            if (deliverable) {
                task += 2;
                signals.add("develop-deliverable");
            } else {
                obs += 1;
                signals.add("develop-unclear");
            }
        }

        Intent intent;
        if (task >= DECISIVE_SCORE && task - obs >= DECISIVE_LEAD) {
            intent = Intent.TASK;
        } else if (obs >= DECISIVE_SCORE && obs - task >= DECISIVE_LEAD) {
            intent = Intent.OBSERVATION;
        } else {
            intent = Intent.UNCLEAR;
        }
        return new Result(intent, task, obs, List.copyOf(signals));
    }

    /**
     * True when a clause ends with a 3rd-person past-tense verb or copula ("yaptı", "oldu", "proaktifti",
     * "yönetmiş"). Turkish verbs come last, so only clause-final words are checked; this avoids nouns such as
     * "maliyeti". First-person forms ("verdim", "konuştuk") are not performance statements about someone else.
     */
    static boolean pastPerformance(String folded) {
        for (String clause : CLAUSE.split(folded)) {
            Matcher m = WORD.matcher(clause);
            String last = null;
            while (m.find()) {
                last = m.group();
            }
            if (last == null || last.length() < 4) {
                continue;
            }
            if (!NOT_PAST.contains(last) && last.matches(".*(?:[dt][iu]|m[iu]s)")) {
                return true;
            }
        }
        return false;
    }
}
