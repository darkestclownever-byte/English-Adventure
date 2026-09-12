/**
 * English Adventure — Backend Cloud Functions (Node 20, firebase-functions v2).
 *
 * Contents:
 *  1. onSubmitAttempt   — server-authoritative reward pipeline (callable).
 *                         Mirrors domain/RewardEngine.kt EXACTLY (XP table,
 *                         star tables, anti-cheat floors, duplicate window).
 *                         Clients switch to this when the RemoteConfig flag
 *                         `server_authoritative_rewards=true`. TODO(wiring):
 *                         fetch the flag in SplashViewModel/AppContainer and
 *                         route ProgressRepository.submitAttempt through this
 *                         callable instead of direct Firestore writes.
 *  2. seedBots          — scheduled every 30 min; idempotently seeds the 12
 *                         fake competitors (users/{uid} + weekly entries) with
 *                         monotonic, time-proportional XP that never outranks
 *                         90% of the current top human.
 *  3. weeklyRollover    — scheduled Mon 00:05 IST; applies league promotions/
 *                         demotions from the previous week's board (bots skip).
 *  4. healthz           — HTTPS liveness probe for uptime monitoring.
 *
 * WEEK-ID CONTRACT (must stay byte-compatible with the app):
 * ids are ISO week-based ("2025-W33") derived from the IST clock (UTC+05:30),
 * matching core/util/TimeUtil.kt `currentWeekId`.
 */

import * as admin from "firebase-admin";
import { FieldValue } from "firebase-admin/firestore";
import {
  CallableRequest,
  HttpsError,
  onCall,
  onRequest,
} from "firebase-functions/v2/https";
import { onSchedule } from "firebase-functions/v2/scheduler";

admin.initializeApp();

const db = admin.firestore();

// =============================================================================
// Shared constants — DO NOT drift from the Kotlin sources they mirror.
// =============================================================================

/** Mirrors domain/RewardEngine.kt. */
const MIN_MS_PER_QUESTION = 1200; // anti-cheat floor: durationMs >= total * 1200
const DUPLICATE_WINDOW_MS = 3000; // same item + same score within 3s => reject
const PASS_PCT = 50; // normal level pass floor
const BOSS_PASS_PCT = 30; // boss pass floor
const PERFECT_BONUS_XP = 30; // extra XP at >=90% on non-boss levels

const KIND_LEVEL = "level";
const KIND_GAME = "game";
const KIND_STORY = "story";
const KIND_DAILY = "daily";
const KIND_REVISION = "revision";
const VALID_KINDS: ReadonlyArray<string> = [
  KIND_LEVEL,
  KIND_GAME,
  KIND_STORY,
  KIND_DAILY,
  KIND_REVISION,
];

const IST_OFFSET_MINUTES = 330; // UTC+05:30
const MS_PER_DAY = 24 * 60 * 60 * 1000;

/** Mirrors domain/StreakRules.kt milestone table. */
interface StreakMilestone {
  readonly day: number;
  readonly xp: number;
  readonly stars: number;
}

const MILESTONE_REWARDS: ReadonlyArray<StreakMilestone> = [
  { day: 3, xp: 20, stars: 5 },
  { day: 7, xp: 50, stars: 10 },
  { day: 14, xp: 100, stars: 20 },
  { day: 30, xp: 200, stars: 40 },
  { day: 60, xp: 400, stars: 80 },
  { day: 100, xp: 600, stars: 120 },
];

/** Mirrors domain/StarRules.kt (normal caps 3, boss stretched to 5). */
function scoreToStars(scorePct: number, isBoss: boolean): number {
  const clamped = Math.min(100, Math.max(0, scorePct));
  if (isBoss) {
    if (clamped >= 90) return 5;
    if (clamped >= 75) return 4;
    if (clamped >= 60) return 3;
    if (clamped >= 45) return 2;
    if (clamped >= 30) return 1;
    return 0;
  }
  if (clamped >= 90) return 3;
  if (clamped >= 75) return 2;
  if (clamped >= 50) return 1;
  return 0;
}

function milestoneFor(day: number): StreakMilestone | null {
  for (const m of MILESTONE_REWARDS) {
    if (m.day === day) return m;
  }
  return null;
}

// =============================================================================
// Time helpers (IST-anchored; byte-compatible with TimeUtil.kt).
// =============================================================================

/** Date shifted into IST so its UTC getters read wall-clock IST values. */
function istShifted(epochMs: number): Date {
  return new Date(epochMs + IST_OFFSET_MINUTES * 60 * 1000);
}

/** "yyyy-MM-dd" in IST — mirrors StreakRules.todayKey(). */
function istTodayKey(epochMs: number): string {
  const d = istShifted(epochMs);
  const y = String(d.getUTCFullYear()).padStart(4, "0");
  const m = String(d.getUTCMonth() + 1).padStart(2, "0");
  const day = String(d.getUTCDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

/** ISO week id ("2025-W33") from an IST-shifted date — mirrors currentWeekId(). */
function isoWeekIdOf(shifted: Date): string {
  const date = new Date(
    Date.UTC(shifted.getUTCFullYear(), shifted.getUTCMonth(), shifted.getUTCDate()),
  );
  const dayNr = (date.getUTCDay() + 6) % 7; // Mon=0 .. Sun=6
  date.setUTCDate(date.getUTCDate() - dayNr + 3); // move to this week's Thursday
  const isoYear = date.getUTCFullYear();
  const firstThursday = new Date(Date.UTC(isoYear, 0, 4));
  const firstDayNr = (firstThursday.getUTCDay() + 6) % 7;
  firstThursday.setUTCDate(firstThursday.getUTCDate() - firstDayNr + 3);
  const week = 1 + Math.round((date.getTime() - firstThursday.getTime()) / (7 * MS_PER_DAY));
  return `${String(isoYear).padStart(4, "0")}-W${String(week).padStart(2, "0")}`;
}

/** Minutes since Monday 00:00 IST for the given IST-shifted date. */
function minutesIntoIsoWeek(shifted: Date): number {
  const dayNr = (shifted.getUTCDay() + 6) % 7;
  return (
    dayNr * 24 * 60 +
    shifted.getUTCHours() * 60 +
    shifted.getUTCMinutes() +
    shifted.getUTCSeconds() / 60
  );
}

function clamp01(v: number): number {
  return Math.min(1, Math.max(0, v));
}

/** FNV-1a 32-bit, normalized to [0,1). Deterministic across runs/devices. */
function stableHash(input: string): number {
  let h = 2166136261;
  for (let i = 0; i < input.length; i++) {
    h ^= input.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return ((h >>> 0) % 100000) / 100000;
}

function asInt(v: unknown): number | null {
  if (typeof v !== "number" || !Number.isFinite(v) || !Number.isInteger(v)) {
    return null;
  }
  return v;
}

function intOf(v: unknown, fallback = 0): number {
  return typeof v === "number" && Number.isFinite(v) ? v : fallback;
}

function strOf(v: unknown): string {
  return typeof v === "string" ? v : "";
}

// =============================================================================
// 1) onSubmitAttempt — server-authoritative rewards (callable).
// =============================================================================

/**
 * Callable input sent by the client. `isBoss` is an OPTIONAL extension over
 * the bare contract because boss levels use a different pass floor (30 vs 50)
 * and the stretched star table; the client knows lesson.kind from bundled
 * assets and forwards it here.
 */
interface SubmitAttemptData {
  uid?: unknown;
  levelOrItemId?: unknown;
  kind?: unknown;
  scorePct?: unknown;
  correct?: unknown;
  total?: unknown;
  durationMs?: unknown;
  clientEpochMs?: unknown;
  isBoss?: unknown;
}

interface StreakPayload {
  current: number;
  longest: number;
  milestoneHit: number;
  milestoneXp: number;
  milestoneStars: number;
}

/** RewardResult-shaped payload (mirrors data/model/GameModels.kt). */
interface RewardResultPayload {
  xpAwarded: number;
  starsAwarded: number;
  totalXp: number;
  totalStars: number;
  streak: StreakPayload;
  accepted: boolean;
  rejectReason: string;
}

function rejectedPayload(reason: string): RewardResultPayload {
  return {
    xpAwarded: 0,
    starsAwarded: 0,
    totalXp: 0,
    totalStars: 0,
    streak: {
      current: 0,
      longest: 0,
      milestoneHit: 0,
      milestoneXp: 0,
      milestoneStars: 0,
    },
    accepted: false,
    rejectReason: reason,
  };
}

/**
 * Server-authoritative attempt submission.
 *
 * Gate order deliberately matches RewardEngine.computeReward():
 *   invalid_score -> invalid_duration/too_fast -> invalid_counts ->
 *   invalid_kind -> duplicate (transaction-read latest audit docs).
 *
 * Duplicate detection reads the newest attempts docs INSIDE the transaction,
 * so two racing submissions cannot both pass the window check.
 */
export const onSubmitAttempt = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 30 },
  async (request: CallableRequest<SubmitAttemptData>): Promise<RewardResultPayload> => {
    // ---- Authentication ------------------------------------------------------
    const auth = request.auth;
    if (!auth) {
      throw new HttpsError("unauthenticated", "Sign-in required to submit attempts.");
    }
    const uid = auth.uid;
    const claimedUid = strOf(request.data?.uid);
    if (claimedUid.length > 0 && claimedUid !== uid) {
      throw new HttpsError("unauthenticated", "uid does not match the signed-in user.");
    }

    // ---- Input extraction + range validation --------------------------------
    const itemKey = strOf(request.data?.levelOrItemId);
    if (itemKey.length < 1 || itemKey.length > 128) {
      throw new HttpsError(
        "invalid-argument",
        "levelOrItemId must be a non-empty string of at most 128 characters.",
      );
    }
    const kind = strOf(request.data?.kind);
    const scorePct = asInt(request.data?.scorePct);
    const correct = asInt(request.data?.correct);
    const total = asInt(request.data?.total);
    const durationMs = asInt(request.data?.durationMs);
    const clientEpochMs = asInt(request.data?.clientEpochMs);
    const isBoss = request.data?.isBoss === true;

    if (scorePct === null || scorePct < 0 || scorePct > 100) {
      return rejectedPayload("invalid_score");
    }
    if (durationMs === null || durationMs < 0 || durationMs > 3600000) {
      return rejectedPayload("invalid_duration");
    }
    if (total === null || total < 1 || total > 200) {
      return rejectedPayload("too_fast");
    }
    if (durationMs < total * MIN_MS_PER_QUESTION) {
      return rejectedPayload("too_fast");
    }
    if (correct === null || correct < 0 || correct > total) {
      return rejectedPayload("invalid_counts");
    }
    if (!VALID_KINDS.includes(kind)) {
      return rejectedPayload("invalid_kind");
    }

    // ---- Clock anchors -------------------------------------------------------
    const nowMs = Date.now();
    const todayKey = istTodayKey(nowMs);
    const yesterdayKey = istTodayKey(nowMs - MS_PER_DAY);
    const weekId = isoWeekIdOf(istShifted(nowMs));
    const shiftedNow = istShifted(nowMs);
    const dayStartMs =
      Date.UTC(
        shiftedNow.getUTCFullYear(),
        shiftedNow.getUTCMonth(),
        shiftedNow.getUTCDate(),
      ) -
      IST_OFFSET_MINUTES * 60 * 1000;

    const outcome = await db.runTransaction<RewardResultPayload>(
      async (tx): Promise<RewardResultPayload> => {
        const userRef = db.collection("users").doc(uid);
        const userSnap = await tx.get(userRef);
        if (!userSnap.exists) {
          throw new HttpsError(
            "failed-precondition",
            "Profile missing; complete onboarding before submitting attempts.",
          );
        }

        // Newest 20 attempts: single-field index on createdAt only, so this
        // needs NO composite index. Covers both duplicate detection (same
        // item/score inside the window) and the once-per-day game star.
        const recentSnap = await tx.get(
          userRef.collection("attempts").orderBy("createdAt", "desc").limit(20),
        );
        let duplicateFound = false;
        let gameStarUsedToday = false;
        recentSnap.forEach((doc) => {
          const d = doc.data();
          if (d["levelOrItemId"] !== itemKey) {
            return;
          }
          const createdRaw = d["createdAt"];
          let createdMs = 0;
          if (createdRaw instanceof admin.firestore.Timestamp) {
            createdMs = createdRaw.toMillis();
          } else if (typeof d["clientEpochMs"] === "number") {
            createdMs = d["clientEpochMs"] as number;
          }
          if (d["kind"] === KIND_GAME && createdMs >= dayStartMs) {
            gameStarUsedToday = true;
          }
          const prevScore = intOf(d["scorePct"], -1);
          if (prevScore === scorePct && nowMs - createdMs < DUPLICATE_WINDOW_MS) {
            duplicateFound = true;
          }
        });
        if (duplicateFound) {
          return rejectedPayload("duplicate");
        }

        // Prior best state for the upgrade-only star delta (levels).
        const progressRef = userRef.collection("progress").doc(itemKey);
        const progressSnap = await tx.get(progressRef);
        const heldStars = intOf(progressSnap.get("stars"), 0);
        const heldBest = intOf(progressSnap.get("bestScorePct"), 0);

        // ---- XP (mirrors RewardEngine exactly) --------------------------------
        let xpAwarded = 0;
        if (kind === KIND_LEVEL) {
          const passed = scorePct >= (isBoss ? BOSS_PASS_PCT : PASS_PCT);
          if (passed) {
            xpAwarded = isBoss ? 100 : 20;
            if (!isBoss && scorePct >= 90) {
              xpAwarded += PERFECT_BONUS_XP;
            }
          }
        } else if (kind === KIND_GAME) {
          xpAwarded = 15;
        } else if (kind === KIND_STORY) {
          xpAwarded = 30;
        } else if (kind === KIND_DAILY) {
          xpAwarded = 100;
        } else if (kind === KIND_REVISION) {
          xpAwarded = 10;
        }

        // ---- Stars ------------------------------------------------------------
        let starsAwarded = 0;
        if (kind === KIND_LEVEL) {
          const earned = scoreToStars(scorePct, isBoss);
          const before = scoreToStars(heldBest, isBoss); // upgrade-only delta
          starsAwarded = Math.max(0, earned - before);
        } else if (kind === KIND_GAME && !gameStarUsedToday) {
          starsAwarded = 1; // once-per-day game star
        }

        // ---- Streak bookkeeping (mirrors ProgressRepository.submitAttempt) ---
        const streakCurrentBefore = intOf(userSnap.get("streakCurrent"), 0);
        const streakLongestBefore = intOf(userSnap.get("streakLongest"), 0);
        const lastActiveDay = strOf(userSnap.get("lastActiveDay"));
        const storedWeekId = strOf(userSnap.get("weekId"));

        const newStreak =
          lastActiveDay === todayKey
            ? Math.max(streakCurrentBefore, 1)
            : lastActiveDay === yesterdayKey
              ? streakCurrentBefore + 1
              : 1;
        const milestone =
          newStreak !== streakCurrentBefore || lastActiveDay !== todayKey
            ? milestoneFor(newStreak)
            : null;
        const milestoneXp = milestone ? milestone.xp : 0;
        const milestoneStars = milestone ? milestone.stars : 0;
        const totalXpAwarded = xpAwarded + milestoneXp;
        const newLongest = Math.max(streakLongestBefore, newStreak);

        // Weekly XP with proper rollover: a fresh ISO week resets the counter
        // to this attempt's award instead of piling onto last week's total.
        const weeklyUpdate =
          storedWeekId === weekId
            ? FieldValue.increment(xpAwarded)
            : xpAwarded;

        tx.update(userRef, {
          xpTotal: FieldValue.increment(totalXpAwarded),
          stars: FieldValue.increment(starsAwarded + milestoneStars),
          weeklyXp: weeklyUpdate,
          weekId,
          streakCurrent: newStreak,
          streakLongest: newLongest,
          lastActiveDay: todayKey,
          updatedAt: FieldValue.serverTimestamp(),
        });

        // Append-only audit doc (immutable per firestore.rules).
        tx.set(userRef.collection("attempts").doc(), {
          levelOrItemId: itemKey,
          kind,
          scorePct,
          correct,
          total,
          durationMs,
          clientEpochMs: clientEpochMs === null ? nowMs : clientEpochMs,
          createdAt: FieldValue.serverTimestamp(),
        });

                // Server-authoritative leaderboard entry update. // deploy fix
        const displayName = strOf(userSnap.get("displayName")) || "Explorer";
        const avatarId = strOf(userSnap.get("avatarId")) || "fox";
        tx.set(
          db.collection("leaderboard_weekly").doc(weekId).collection("entries").doc(uid),
          {
            uid,
            name: displayName,
            avatarId,
            weeklyXp: FieldValue.increment(xpAwarded),
            isBot: false,
            updatedAt: FieldValue.serverTimestamp(),
          },
          { merge: true },
        );
// Max-star/best-score merge for levels only.
        if (kind === KIND_LEVEL) {
          tx.set(
            progressRef,
            {
              levelId: itemKey,
              stars: Math.max(heldStars, scoreToStars(scorePct, isBoss)),
              bestScorePct: Math.max(heldBest, scorePct),
              attempts: FieldValue.increment(1),
              completedAt: nowMs,
            },
            { merge: true },
          );
        }

        return {
          xpAwarded,
          starsAwarded,
          totalXp: intOf(userSnap.get("xpTotal"), 0) + totalXpAwarded,
          totalStars:
            intOf(userSnap.get("stars"), 0) + starsAwarded + milestoneStars,
          streak: {
            current: newStreak,
            longest: newLongest,
            milestoneHit: milestone ? milestone.day : 0,
            milestoneXp,
            milestoneStars,
          },
          accepted: true,
          rejectReason: "",
        };
      },
    );

    return outcome;
  },
);

// =============================================================================
// 2) seedBots — scheduled every 30 minutes.
// =============================================================================

interface BotSpec {
  readonly uid: string;
  readonly name: string;
  readonly avatarId: string;
  /** Realistic weekly target spread (400..1600). */
  readonly targetWeekly: number;
}

const BOTS: ReadonlyArray<BotSpec> = [
  { uid: "bot_grammar_master", name: "Grammar Master", avatarId: "owl", targetWeekly: 1500 },
  { uid: "bot_word_wizard", name: "Word Wizard", avatarId: "wizard", targetWeekly: 1300 },
  { uid: "bot_english_champ", name: "English Champ", avatarId: "lion", targetWeekly: 1600 },
  { uid: "bot_quiz_king", name: "Quiz King", avatarId: "king", targetWeekly: 1100 },
  { uid: "bot_sentence_hero", name: "Sentence Hero", avatarId: "hero", targetWeekly: 900 },
  { uid: "bot_tense_master", name: "Tense Master", avatarId: "fox", targetWeekly: 1200 },
  { uid: "bot_vocab_viper", name: "Vocab Viper", avatarId: "snake", targetWeekly: 800 },
  { uid: "boss_slayer", name: "Boss Slayer", avatarId: "dragon", targetWeekly: 1400 },
  { uid: "star_seekers", name: "Star Seekers", avatarId: "star", targetWeekly: 700 },
  { uid: "little_shakespeare", name: "Little Shakespeare", avatarId: "book", targetWeekly: 1000 },
  { uid: "noun_ninja", name: "Noun Ninja", avatarId: "ninja", targetWeekly: 600 },
  { uid: "past_perfect_pro", name: "Past Perfect Pro", avatarId: "clock", targetWeekly: 500 },
];

/**
 * Idempotently seeds the 12 competitor bots for the CURRENT ISO week:
 *   weeklyXp = floor(weekFraction * targetWeekly * (0.9 + 0.2*stableHash))
 * where weekFraction = minutesIntoWeek/(7*24*60) clamped to 0..1, giving a
 * smooth, realistic climb toward each bot's Sunday target.
 *
 * Guarantees:
 *  - Monotonic: a transaction performs a MAX-write against the existing
 *    value, so repeated runs never decrease a bot's published XP.
 *  - Human safety ceiling: when at least one human entry exists, every bot
 *    XP is additionally capped at 90% of the current top-human value.
 *  - Bot identity lives ONLY here (Admin SDK bypasses security rules).
 */
export const seedBots = onSchedule(
  { schedule: "every 30 minutes", timeZone: "Asia/Kolkata", region: "us-central1" },
  async (): Promise<void> => {
    const nowMs = Date.now();
    const shifted = istShifted(nowMs);
    const weekId = isoWeekIdOf(shifted);
    const weekFraction = clamp01(minutesIntoIsoWeek(shifted) / (7 * 24 * 60));

    // Top-of-board scan WITHOUT composite indexes (single-field orderBy on
    // weeklyXp only); skip bot rows in-memory to find the top human.
    const boardSnap = await db
      .collection("leaderboard_weekly")
      .doc(weekId)
      .collection("entries")
      .orderBy("weeklyXp", "desc")
      .limit(25)
      .get();
    let topHumanXp = 0;
    boardSnap.forEach((doc) => {
      if (doc.get("isBot") === true) {
        return;
      }
      const v = intOf(doc.get("weeklyXp"), 0);
      if (v > topHumanXp) {
        topHumanXp = v;
      }
    });
    const humanCeiling =
      topHumanXp > 0 ? Math.floor(topHumanXp * 0.9) : Number.MAX_SAFE_INTEGER;

    for (const bot of BOTS) {
      // 2a) Ensure the profile document exists (never overwritten once real).
      const userRef = db.collection("users").doc(bot.uid);
      const userSnap = await userRef.get();
      if (!userSnap.exists) {
        await userRef.set({
          uid: bot.uid,
          displayName: bot.name,
          photoUrl: "",
          avatarId: bot.avatarId,
          gradeLevel: 5,
          xpTotal: 0,
          weeklyXp: 0,
          weekId: "",
          stars: 0,
          streakCurrent: 0,
          streakLongest: 0,
          lastActiveDay: "",
          league: "bronze",
          achievements: [],
          stats: {},
          isBot: true,
          createdAt: FieldValue.serverTimestamp(),
        });
      }

      // 2b) Compute this run's target and monotonic-max publish it.
      const jitter = stableHash(`${bot.uid}|${weekId}`); // stable per uid+week
      const rawTarget = weekFraction * bot.targetWeekly * (0.9 + 0.2 * jitter);
      const cappedTarget = Math.min(Math.floor(rawTarget), humanCeiling);

      const entryRef = db
        .collection("leaderboard_weekly")
        .doc(weekId)
        .collection("entries")
        .doc(bot.uid);
      await db.runTransaction(async (tx) => {
        const snap = await tx.get(entryRef);
        const existing = intOf(snap.get("weeklyXp"), 0);
        tx.set(
          entryRef,
          {
            uid: bot.uid,
            name: bot.name,
            avatarId: bot.avatarId,
            weeklyXp: Math.max(existing, cappedTarget),
            isBot: true,
            updatedAt: FieldValue.serverTimestamp(),
          },
          { merge: false },
        );
      });
    }

    console.log(
      `seedBots(${weekId}): weekFraction=${weekFraction.toFixed(4)} ` +
        `humanCeiling=${topHumanXp > 0 ? String(humanCeiling) : "none"} bots=${BOTS.length}`,
    );
  },
);

// =============================================================================
// 3) weeklyRollover — Mondays 00:05 IST.
// =============================================================================

const LEAGUE_LADDER: ReadonlyArray<string> = [
  "bronze",
  "silver",
  "gold",
  "platinum",
  "diamond",
  "master",
];
const PROMOTE_ZONE = 3; // mirrors LeagueTiers.PROMOTE_ZONE

/**
 * Applies league transitions from the PREVIOUS week's board (ordered by
 * weeklyXp desc):
 *   - ranks <= 3 promote one tier (Master stays);
 *   - bottom ~20% demote one tier (Bronze stays);
 *   - everyone else keeps their tier.
 * Bots are skipped entirely. Previous-week entries remain in place as a
 * frozen archive; only transition counts are logged.
 */
export const weeklyRollover = onSchedule(
  { schedule: "5 0 * * 1", timeZone: "Asia/Kolkata", region: "us-central1" },
  async (): Promise<void> => {
    const prevWeekId = isoWeekIdOf(istShifted(Date.now() - 7 * MS_PER_DAY));
    const entriesSnap = await db
      .collection("leaderboard_weekly")
      .doc(prevWeekId)
      .collection("entries")
      .orderBy("weeklyXp", "desc")
      .limit(500)
      .get();

    const totalPlayers = entriesSnap.size;
    const demoteZoneSize =
      totalPlayers <= 0 ? 0 : Math.max(1, Math.floor(totalPlayers / 5));

    let rank = 0;
    let promoted = 0;
    let demoted = 0;
    let botsSkipped = 0;

    for (const entry of entriesSnap.docs) {
      rank += 1;
      if (entry.get("isBot") === true) {
        botsSkipped += 1;
        continue; // bots never enter the human league ladder
      }
      const uid = strOf(entry.get("uid")).length > 0 ? strOf(entry.get("uid")) : entry.id;
      const userRef = db.collection("users").doc(uid);
      const userSnap = await userRef.get();
      const currentLeague = strOf(userSnap.get("league"));
      const idx = Math.max(LEAGUE_LADDER.indexOf(currentLeague), 0);

      let nextLeague = LEAGUE_LADDER[idx];
      if (rank <= PROMOTE_ZONE) {
        nextLeague = LEAGUE_LADDER[Math.min(idx + 1, LEAGUE_LADDER.length - 1)];
        promoted += 1;
      } else if (rank > totalPlayers - demoteZoneSize) {
        nextLeague = LEAGUE_LADDER[Math.max(idx - 1, 0)];
        demoted += 1;
      }
      if (nextLeague !== currentLeague) {
        await userRef.update({ league: nextLeague });
      }
    }

    console.log(
      `weeklyRollover(${prevWeekId}): archived=${totalPlayers} ` +
        `promoted=${promoted} demoted=${demoted} botsSkipped=${botsSkipped}`,
    );
  },
);

// =============================================================================
// 4) healthz — HTTPS liveness probe.
// =============================================================================

/** Returns 200 "ok" for uptime monitors / smoke tests. */
export const healthz = onRequest(
  { region: "us-central1" },
  (_request, response) => {
    response.status(200).send("ok");
  },
);

// =============================================================================
// 5) claimAdReward — AdMob rewarded-interstitial reward grant (callable).
// =============================================================================

interface ClaimAdRewardData {
  uid?: unknown;
  adEventId?: unknown;
}

interface ClaimAdRewardPayload {
  stars: number;
  totalStars: number;
  adEventId: string;
}

/**
 * Server-authoritative AdMob rewarded-interstitial reward.
 *
 * SECURITY INVARIANTS (enforced server-side, never trust the client):
 *  1. Caller is signed in; `uid` is read from the verified token.
 *  2. `adEventId` must be a unique string of >= 10 chars. We use it as a
 *     document id inside `adRewardDeduplication/{uid}/events/{adEventId}`.
 *     A transaction insert guarantees single-use; replays fail with
 *     "already-exists".
 *  3. Daily cap: max 10 successful claims per uid per IST calendar day.
 *  4. Reward amount is the constant `AD_REWARD_STARS` (2), NOT a client arg.
 *  5. Profile document is auto-created if missing so brand-new accounts
 *     still receive the credit (same shape as seedBots).
 *
 * Failure modes:
 *  - unauthenticated       -> client must sign in again
 *  - invalid-argument      -> adEventId missing/malformed
 *  - already-exists        -> duplicate (server refuses to double-credit)
 *  - resource-exhausted    -> daily cap reached
 */
export const claimAdReward = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 20 },
  async (
    request: CallableRequest<ClaimAdRewardData>,
  ): Promise<ClaimAdRewardPayload> => {
    const auth = request.auth;
    if (!auth) {
      throw new HttpsError("unauthenticated", "Sign-in required to claim rewards.");
    }
    const uid = auth.uid;
    const claimedUid = strOf(request.data?.uid);
    if (claimedUid.length > 0 && claimedUid !== uid) {
      throw new HttpsError("unauthenticated", "uid does not match signed-in user.");
    }
    const adEventId = strOf(request.data?.adEventId);
    if (adEventId.length < 10 || adEventId.length > 128) {
      throw new HttpsError(
        "invalid-argument",
        "adEventId must be a 10-128 character string.",
      );
    }

    const AD_REWARD_STARS = 2;
    const DAILY_LIMIT = 10;
    const nowMs = Date.now();
    const todayKey = istTodayKey(nowMs);

    const dedupRef = db
      .collection("adRewardDeduplication")
      .doc(uid)
      .collection("events")
      .doc(adEventId);
    const counterRef = db
      .collection("adRewardDeduplication")
      .doc(uid)
      .collection("dailyCounter")
      .doc(todayKey);
    const userRef = db.collection("users").doc(uid);

    // Pre-check: does the adEventId exist? cheaper than full transaction.
    const dedupPre = await dedupRef.get();
    if (dedupPre.exists) {
      throw new HttpsError(
        "already-exists",
        "This ad reward has already been claimed.",
      );
    }

    await db.runTransaction<{ stars: number; totalStars: number }>(
      async (tx): Promise<{ stars: number; totalStars: number }> => {
        const dedupInTx = await tx.get(dedupRef);
        if (dedupInTx.exists) {
          throw new HttpsError(
            "already-exists",
            "This ad reward has already been claimed.",
          );
        }
        const counterInTx = await tx.get(counterRef);
        const usedToday = intOf(counterInTx.get("count"), 0);
        if (usedToday >= DAILY_LIMIT) {
          throw new HttpsError(
            "resource-exhausted",
            "Daily ad reward limit reached. Come back tomorrow!",
          );
        }

        // Mark adEventId as used BEFORE crediting — atomic.
        tx.set(dedupRef, {
          uid,
          claimedAt: FieldValue.serverTimestamp(),
        });
        tx.set(
          counterRef,
          { count: FieldValue.increment(1) },
          { merge: true },
        );

        // Ensure the user profile exists so a brand-new account still works.
        const userSnap = await tx.get(userRef);
        if (!userSnap.exists) {
          tx.set(userRef, {
            uid,
            displayName: "Explorer",
            photoUrl: "",
            avatarId: "panda",
            gradeLevel: 1,
            xpTotal: 0,
            weeklyXp: 0,
            weekId: "",
            stars: 0,
            streakCurrent: 0,
            streakLongest: 0,
            lastActiveDay: "",
            league: "bronze",
            achievements: [],
            stats: {},
            createdAt: FieldValue.serverTimestamp(),
          });
        }

        tx.update(userRef, {
          stars: FieldValue.increment(AD_REWARD_STARS),
          updatedAt: FieldValue.serverTimestamp(),
        });

        const totalStars = intOf(userSnap.get("stars"), 0) + AD_REWARD_STARS;
        return { stars: AD_REWARD_STARS, totalStars };
      },
    ).then((reward) => reward);

    // Recompute totalStars outside the tx (tx already committed; read again).
    const finalSnap = await userRef.get();
    return {
      stars: AD_REWARD_STARS,
      totalStars: intOf(finalSnap.get("stars"), 0),
      adEventId,
    };
  },
);
