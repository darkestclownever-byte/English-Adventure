/**
 * English Adventure — Backend Cloud Functions (Node 20, firebase-functions v2).
 *
 * Contents:
 *  1. onSubmitAttempt   — authenticated, server-authoritative rewards and leaderboard (callable).
 *  2. seedBots          — scheduled every 30 min; seeds the weekly leaderboard bots.
 *  3. weeklyRollover    — scheduled Mon 00:05 IST; applies league promotions/demotions.
 *  4. healthz           — HTTPS liveness probe for uptime monitoring.
 *  5. AdMob rewarded SSV — server-issued ad sessions, signature verification, and idempotent reward grants.
 *  6. Economy callables — daily claims, shop, hints, achievements, and vocabulary.
 *  7. deleteUserAccount — authenticated permanent data/account deletion (callable).
 *
 * WEEK-ID CONTRACT (must stay byte-compatible with the app):
 * ids are ISO week-based ("2025-W33") derived from the IST clock (UTC+05:30),
 * matching core/util/TimeUtil.kt `currentWeekId`.
 */

import * as admin from "firebase-admin";
import { createHash, randomBytes } from "node:crypto";
import { FieldValue, Timestamp } from "firebase-admin/firestore";
import {
  CallableRequest,
  HttpsError,
  onCall,
  onRequest,
} from "firebase-functions/v2/https";
import { defineString } from "firebase-functions/params";
import { onSchedule } from "firebase-functions/v2/scheduler";
import {
  AdMobSsvError,
  ParsedAdMobSsvCallback,
  verifyAdMobSsvCallback,
} from "./admobSsv";
import {
  GAME_QUESTION_COUNTS,
  LEVEL_REWARD_CATALOG,
  STORY_QUESTION_COUNTS,
} from "./rewardCatalog";
import {
  ACHIEVEMENT_ECONOMY_CATALOG,
  DAILY_REWARD_PAIRS,
  HINT_TIER_COSTS,
  SHOP_ECONOMY_CATALOG,
} from "./economyCatalog";
import { VOCABULARY_WORD_IDS } from "./vocabularyCatalog";

admin.initializeApp();

const db = admin.firestore();
const ADMOB_REWARDED_UNIT_ID = defineString("ADMOB_REWARDED_INTERSTITIAL_UNIT_ID", {
  default: "",
});
const AD_REWARD_ITEM = "stars";
const AD_REWARD_AMOUNT = 2;
const AD_REWARD_SESSION_TTL_MS = 24 * 60 * 60 * 1000;
const MAX_ADMOB_CALLBACK_AGE_MS = 7 * 24 * 60 * 60 * 1000;
const MAX_ADMOB_FUTURE_SKEW_MS = 5 * 60 * 1000;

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
const KIND_REVISION = "revision";
const VALID_KINDS: ReadonlyArray<string> = [
  KIND_LEVEL,
  KIND_GAME,
  KIND_STORY,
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
 * Callable input sent by the client. `isBoss` is retained for compatibility
 * with older app builds, but the server ignores it and derives boss status
 * from the server-owned reward catalog.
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
 * Input validation uses a server-owned catalog for level/game/story IDs,
 * correct question counts, and boss status. Score must equal floor(correct/total).
 * Rewards are persisted by the Admin SDK; client-provided IDs, score, answers,
 * and elapsed time remain untrusted and are not cheat-proof.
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

    let expectedTotal: number;
    let isBoss = false;
    if (kind === KIND_LEVEL) {
      const level = LEVEL_REWARD_CATALOG[itemKey];
      if (!level) return rejectedPayload("invalid_item");
      expectedTotal = level.totalQuestions;
      isBoss = level.isBoss;
    } else if (kind === KIND_GAME) {
      const gameTotal = GAME_QUESTION_COUNTS[itemKey];
      if (gameTotal === undefined) return rejectedPayload("invalid_item");
      expectedTotal = gameTotal;
    } else if (kind === KIND_STORY) {
      const storyTotal = STORY_QUESTION_COUNTS[itemKey];
      if (storyTotal === undefined) return rejectedPayload("invalid_item");
      expectedTotal = storyTotal;
    } else if (kind === KIND_REVISION && itemKey === "revision_session") {
      expectedTotal = total;
    } else {
      return rejectedPayload("invalid_item");
    }

    if (kind !== KIND_REVISION && total !== expectedTotal) {
      return rejectedPayload("invalid_counts");
    }
    if (scorePct !== Math.floor((correct * 100) / total)) {
      return rejectedPayload("invalid_score");
    }

    // ---- Clock anchors -------------------------------------------------------
    const nowMs = Date.now();
    const todayKey = istTodayKey(nowMs);
    const yesterdayKey = istTodayKey(nowMs - MS_PER_DAY);
    const weekId = isoWeekIdOf(istShifted(nowMs));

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

        // Newest 20 attempts: single-field index on createdAt only; used to
        // reject immediate duplicate submissions. Reward guards below enforce
        // the daily activity caps independently of this small audit window.
        const recentSnap = await tx.get(
          userRef.collection("attempts").orderBy("createdAt", "desc").limit(20),
        );
        let duplicateFound = false;
        recentSnap.forEach((doc) => {
          const d = doc.data();
          if (d["levelOrItemId"] !== itemKey || d["kind"] !== kind) return;
          const createdRaw = d["createdAt"];
          let createdMs = 0;
          if (createdRaw instanceof admin.firestore.Timestamp) {
            createdMs = createdRaw.toMillis();
          } else if (typeof d["clientEpochMs"] === "number") {
            createdMs = d["clientEpochMs"] as number;
          }
          const prevScore = intOf(d["scorePct"], -1);
          if (prevScore === scorePct && nowMs - createdMs < DUPLICATE_WINDOW_MS) {
            duplicateFound = true;
          }
        });
        if (duplicateFound) {
          return rejectedPayload("duplicate");
        }

        // Per-day game/story/revision reward guards are server-only subdocuments.
        const activityRewardRef = userRef
          .collection("rewardClaims")
          .doc(`${todayKey}_${kind}_${itemKey}`);
        const activityRewardSnap =
          kind === KIND_LEVEL ? null : await tx.get(activityRewardRef);
        const activityRewardUsed = activityRewardSnap?.exists === true;

        // Prior best state for the upgrade-only star delta and one-time level XP.
        const progressRef = userRef.collection("progress").doc(itemKey);
        const progressSnap = await tx.get(progressRef);
        const heldStars = intOf(progressSnap.get("stars"), 0);
        const heldBest = intOf(progressSnap.get("bestScorePct"), 0);
        const levelXpAlreadyAwarded = progressSnap.get("xpAwarded") === true;

        // XP and repeat rewards are capped by server-owned state.
        let xpAwarded = 0;
        let markLevelXpAwarded = false;
        let starsAwarded = 0;
        if (kind === KIND_LEVEL) {
          const passed = scorePct >= (isBoss ? BOSS_PASS_PCT : PASS_PCT);
          if (passed && !levelXpAlreadyAwarded) {
            xpAwarded = isBoss ? 100 : 20;
            if (!isBoss && scorePct >= 90) xpAwarded += PERFECT_BONUS_XP;
            markLevelXpAwarded = true;
          }
          const earned = scoreToStars(scorePct, isBoss);
          const before = scoreToStars(heldBest, isBoss);
          starsAwarded = Math.max(0, earned - before);
        } else if (!activityRewardUsed && kind === KIND_GAME) {
          xpAwarded = 15;
          starsAwarded = 1;
        } else if (!activityRewardUsed && kind === KIND_STORY) {
          xpAwarded = 30;
        } else if (!activityRewardUsed && kind === KIND_REVISION) {
          xpAwarded = 10;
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

        if (kind !== KIND_LEVEL && xpAwarded > 0) {
          tx.create(activityRewardRef, {
            date: todayKey,
            kind,
            levelOrItemId: itemKey,
            claimedAt: FieldValue.serverTimestamp(),
          });
        }

        const profileUpdate: Record<string, unknown> = {
          xpTotal: FieldValue.increment(totalXpAwarded),
          stars: FieldValue.increment(starsAwarded + milestoneStars),
          weeklyXp: weeklyUpdate,
          weekId,
          streakCurrent: newStreak,
          streakLongest: newLongest,
          lastActiveDay: todayKey,
          updatedAt: FieldValue.serverTimestamp(),
        };
        if (kind === KIND_LEVEL) {
          profileUpdate["stats.testsCompleted"] = FieldValue.increment(1);
          if (scorePct === 100) {
            profileUpdate["stats.perfectTests"] = FieldValue.increment(1);
          }
          if (markLevelXpAwarded) {
            profileUpdate["stats.lessonsCompleted"] = FieldValue.increment(1);
          }
        } else if (kind === KIND_GAME) {
          profileUpdate["stats.gamesPlayed"] = FieldValue.increment(1);
        } else if (kind === KIND_STORY) {
          profileUpdate["stats.storiesCompleted"] = FieldValue.increment(1);
        }
        tx.update(userRef, profileUpdate);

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

        // Server-authoritative leaderboard entry update.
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
              xpAwarded: levelXpAlreadyAwarded || markLevelXpAwarded,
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
// 5) AdMob rewarded SSV — reward credit is server-authenticated and idempotent.
// =============================================================================

/**
 * Starts one server-tracked rewarded-ad session. The returned opaque session ID
 * is sent to AdMob as custom_data alongside a random session-scoped user_id.
 * The signed SSV callback must echo both values; the backend resolves its owner
 * from the server-only session record and never discloses the Firebase UID to AdMob.
 */
export const createAdRewardSession = onCall(
  { region: "us-central1", memory: "128MiB", timeoutSeconds: 15 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const adUnitId = configuredAdMobRewardedUnitId();
    if (!adUnitId) {
      throw new HttpsError(
        "failed-precondition",
        "Rewarded ads are not configured on the server.",
      );
    }

    const userRef = db.collection("users").doc(uid);
    const sessionId = randomBytes(32).toString("base64url");
    // Never send the Firebase UID to AdMob. This random, per-session token is
    // only a pseudonymous SSV correlation value, stored with the owner server-side.
    const adMobUserId = randomBytes(24).toString("base64url");
    const createdAtMs = Date.now();
    const expiresAt = Timestamp.fromMillis(createdAtMs + AD_REWARD_SESSION_TTL_MS);
    const sessionRef = db.collection("adRewardSessions").doc(sessionId);
    await db.runTransaction(async (tx) => {
      const userSnap = await tx.get(userRef);
      if (!userSnap.exists) {
        throw new HttpsError("failed-precondition", "Profile missing.");
      }
      tx.create(sessionRef, {
        uid,
        adMobUserId,
        status: "pending",
        adUnitId,
        rewardItem: AD_REWARD_ITEM,
        rewardAmount: AD_REWARD_AMOUNT,
        createdAtMs,
        createdAt: FieldValue.serverTimestamp(),
        expiresAt,
      });
    });

    return {
      sessionId,
      customData: sessionId,
      userId: adMobUserId,
      expiresAtMs: expiresAt.toMillis(),
    };
  },
);

/**
 * Reports SSV status only. This callable never grants stars; the public HTTP
 * endpoint below is the only code path that can write the rewarded-ad ledger.
 */
export const claimAdReward = onCall(
  { region: "us-central1", memory: "128MiB", timeoutSeconds: 10 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const sessionId = strOf(request.data?.sessionId);
    if (!/^[A-Za-z0-9_-]{43}$/.test(sessionId)) {
      throw new HttpsError("invalid-argument", "Invalid reward session ID.");
    }

    const sessionRef = db.collection("adRewardSessions").doc(sessionId);
    const sessionSnap = await sessionRef.get();
    if (!sessionSnap.exists || sessionSnap.get("uid") !== uid) {
      throw new HttpsError("not-found", "Reward session not found.");
    }

    const status = strOf(sessionSnap.get("status"));
    if (status === "rewarded") {
      const stars = asInt(sessionSnap.get("starsAwarded"));
      const totalStars = asInt(sessionSnap.get("totalStars"));
      if (stars === null || totalStars === null) {
        throw new HttpsError("internal", "Reward receipt is incomplete.");
      }
      return { status, sessionId, stars, totalStars };
    }
    if (status === "pending") {
      const expiresAt = sessionSnap.get("expiresAt");
      if (expiresAt instanceof Timestamp && expiresAt.toMillis() <= Date.now()) {
        return { status: "expired", sessionId };
      }
      return { status, sessionId };
    }
    if (status === "expired" || status === "rejected") {
      return { status, sessionId };
    }
    throw new HttpsError("failed-precondition", "Reward session is not claimable.");
  },
);

/**
 * AdMob's public SSV callback. The exact raw query bytes are signature-checked
 * against Google's rotating verifier keys before any Firestore read or write.
 * Invalid or mismatched callbacks never mutate a profile. Transient key-server
 * and Firestore failures return 503/500 so AdMob can retry.
 */
export const admobRewardSsv = onRequest(
  {
    region: "us-central1",
    memory: "256MiB",
    timeoutSeconds: 30,
    maxInstances: 10,
    invoker: "public",
  },
  async (request, response) => {
    response.set("Cache-Control", "no-store");
    if (request.method !== "GET") {
      response.set("Allow", "GET").status(405).send("Method not allowed.");
      return;
    }

    const expectedAdUnitId = configuredAdMobRewardedUnitId();
    if (!expectedAdUnitId) {
      response.status(503).send("Rewarded SSV is not configured.");
      return;
    }

    let callback: ParsedAdMobSsvCallback;
    try {
      callback = await verifyAdMobSsvCallback(request.originalUrl || request.url);
    } catch (error: unknown) {
      if (error instanceof AdMobSsvError && error.kind === "keys_unavailable") {
        response.status(503).send("Verifier keys temporarily unavailable.");
      } else {
        response.status(400).send("Invalid SSV callback.");
      }
      return;
    }

    const callbackTimestampMs = /^\d{13}$/.test(callback.timestamp)
      ? Number(callback.timestamp)
      : Number.NaN;
    const nowMs = Date.now();
    const validAdMobUserId = /^[A-Za-z0-9_-]{32}$/.test(callback.userId);
    const validSessionId = /^[A-Za-z0-9_-]{43}$/.test(callback.customData);
    const validTransactionId = /^[\x21-\x7e]{1,256}$/.test(callback.transactionId);
    if (
      callback.adUnit !== expectedAdUnitId ||
      callback.rewardItem !== AD_REWARD_ITEM ||
      callback.rewardAmount !== String(AD_REWARD_AMOUNT) ||
      !validAdMobUserId ||
      !validSessionId ||
      !validTransactionId ||
      !Number.isSafeInteger(callbackTimestampMs) ||
      callbackTimestampMs > nowMs + MAX_ADMOB_FUTURE_SKEW_MS ||
      callbackTimestampMs < nowMs - MAX_ADMOB_CALLBACK_AGE_MS
    ) {
      // Signature is valid, so this payload is a permanent policy mismatch.
      // Acknowledge it to avoid retries; no profile mutation has occurred.
      console.warn("Verified AdMob callback rejected by configured reward policy.");
      response.status(200).send("OK");
      return;
    }

    const sessionId = callback.customData;
    const transactionIdHash = createHash("sha256")
      .update(callback.transactionId, "utf8")
      .digest("hex");
    const sessionRef = db.collection("adRewardSessions").doc(sessionId);
    const dedupRef = db.collection("adRewardTransactions").doc(transactionIdHash);

    try {
      const outcome = await db.runTransaction(async (tx) => {
        const [dedupSnap, sessionSnap] = await Promise.all([
          tx.get(dedupRef),
          tx.get(sessionRef),
        ]);
        if (dedupSnap.exists) return "duplicate";
        if (!sessionSnap.exists) return "missing-session";

        const session = sessionSnap.data() ?? {};
        const uid = session.uid;
        if (
          typeof uid !== "string" ||
          !/^[A-Za-z0-9_-]{1,128}$/.test(uid) ||
          session.adMobUserId !== callback.userId ||
          session.adUnitId !== expectedAdUnitId ||
          session.rewardItem !== AD_REWARD_ITEM ||
          session.rewardAmount !== AD_REWARD_AMOUNT
        ) {
          return "session-mismatch";
        }
        if (session.status !== "pending") return "already-consumed";

        const userRef = db.collection("users").doc(uid);
        const userSnap = await tx.get(userRef);
        const expiresAt = session.expiresAt;
        const sessionCreatedAtMs = session.createdAtMs;
        if (
          !(expiresAt instanceof Timestamp) ||
          expiresAt.toMillis() <= Date.now() ||
          !Number.isSafeInteger(sessionCreatedAtMs) ||
          callbackTimestampMs < sessionCreatedAtMs - MAX_ADMOB_FUTURE_SKEW_MS ||
          callbackTimestampMs > expiresAt.toMillis()
        ) {
          tx.update(sessionRef, {
            status: "expired",
            updatedAt: FieldValue.serverTimestamp(),
          });
          return "expired";
        }
        if (!userSnap.exists) {
          tx.update(sessionRef, {
            status: "rejected",
            rejectionReason: "profile_missing",
            updatedAt: FieldValue.serverTimestamp(),
          });
          return "profile-missing";
        }

        const currentStars = asInt(userSnap.get("stars"));
        if (currentStars === null || currentStars < 0 || currentStars > 2_000_000_000) {
          tx.update(sessionRef, {
            status: "rejected",
            rejectionReason: "invalid_profile_balance",
            updatedAt: FieldValue.serverTimestamp(),
          });
          return "invalid-profile-balance";
        }
        const totalStars = currentStars + AD_REWARD_AMOUNT;
        tx.create(dedupRef, {
          uid,
          sessionId,
          transactionIdHash,
          adUnitId: expectedAdUnitId,
          rewardItem: AD_REWARD_ITEM,
          rewardAmount: AD_REWARD_AMOUNT,
          callbackTimestampMs,
          createdAt: FieldValue.serverTimestamp(),
        });
        tx.update(userRef, {
          stars: FieldValue.increment(AD_REWARD_AMOUNT),
          updatedAt: FieldValue.serverTimestamp(),
        });
        tx.update(sessionRef, {
          status: "rewarded",
          starsAwarded: AD_REWARD_AMOUNT,
          totalStars,
          transactionIdHash,
          rewardedAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        });
        return "credited";
      });

      if (outcome !== "credited" && outcome !== "duplicate") {
        console.warn(`AdMob SSV callback acknowledged without reward (${outcome}).`);
      }
      // Always acknowledge verified duplicate/expired/unknown sessions to stop retries.
      response.status(200).send("OK");
    } catch (error: unknown) {
      console.error("AdMob SSV Firestore transaction failed.", error);
      response.status(500).send("Reward processing failed; retry later.");
    }
  },
);

function configuredAdMobRewardedUnitId(): string {
  const unitId = ADMOB_REWARDED_UNIT_ID.value().trim();
  return /^ca-app-pub-\d{16}\/\d+$/.test(unitId) &&
    !unitId.startsWith("ca-app-pub-3940256099942544")
    ? unitId
    : "";
}

// =============================================================================
// 6) Economy callables — the client never writes stars or inventory directly.
// =============================================================================

function requireCallableUid(request: CallableRequest<Record<string, unknown>>): string {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign-in required.");
  }
  const claimedUid = strOf(request.data?.uid);
  if (claimedUid.length > 0 && claimedUid !== request.auth.uid) {
    throw new HttpsError("unauthenticated", "uid does not match the signed-in user.");
  }
  return request.auth.uid;
}

/** A one-per-day, bounded claim for one of the bundled daily reward amounts. */
export const claimDailyReward = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 20 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const date = strOf(request.data?.date);
    const target = asInt(request.data?.target);
    const xpReward = asInt(request.data?.xpReward);
    const starReward = asInt(request.data?.starReward);
    const todayKey = istTodayKey(Date.now());

    if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || date !== todayKey) {
      throw new HttpsError("invalid-argument", "Only today's challenge can be claimed.");
    }
    if (target === null || target < 1 || target > 25) {
      throw new HttpsError("invalid-argument", "Invalid daily challenge target.");
    }
    if (
      xpReward === null ||
      starReward === null ||
      !DAILY_REWARD_PAIRS.has(`${xpReward}:${starReward}`)
    ) {
      throw new HttpsError("invalid-argument", "Daily reward does not match the bundled catalog.");
    }

    const userRef = db.collection("users").doc(uid);
    const dailyRef = userRef.collection("daily").doc(date);
    const claimRef = userRef.collection("dailyClaims").doc(date);

    return db.runTransaction(async (tx) => {
      const [userSnap, dailySnap, claimSnap] = await Promise.all([
        tx.get(userRef),
        tx.get(dailyRef),
        tx.get(claimRef),
      ]);
      if (!userSnap.exists) {
        throw new HttpsError("failed-precondition", "Profile missing.");
      }
      if (claimSnap.exists || dailySnap.get("claimed") === true) {
        throw new HttpsError("already-exists", "Daily reward already claimed.");
      }
      const progress = intOf(dailySnap.get("progress"), 0);
      const savedTarget = intOf(dailySnap.get("target"), -1);
      if (
        !dailySnap.exists ||
        dailySnap.get("date") !== date ||
        savedTarget !== target ||
        progress < target
      ) {
        throw new HttpsError("failed-precondition", "Daily challenge is not complete.");
      }

      tx.create(claimRef, {
        date,
        xpReward,
        starReward,
        claimedAt: FieldValue.serverTimestamp(),
      });
      tx.update(dailyRef, {
        claimed: true,
        claimedAt: FieldValue.serverTimestamp(),
      });
      tx.update(userRef, {
        xpTotal: FieldValue.increment(xpReward),
        stars: FieldValue.increment(starReward),
        updatedAt: FieldValue.serverTimestamp(),
      });
      return { date, progress, target, claimed: true, xpReward, starReward };
    });
  },
);

/** Charges only the prices in the server-owned shop catalog. */
export const purchaseShopItem = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 20 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const itemId = strOf(request.data?.itemId);
    const item = Object.prototype.hasOwnProperty.call(SHOP_ECONOMY_CATALOG, itemId)
      ? SHOP_ECONOMY_CATALOG[itemId]
      : undefined;
    if (!item) {
      throw new HttpsError("invalid-argument", "Unknown shop item.");
    }

    const userRef = db.collection("users").doc(uid);
    const inventoryRef = userRef.collection("inventory").doc(itemId);
    return db.runTransaction(async (tx) => {
      const [userSnap, inventorySnap] = await Promise.all([
        tx.get(userRef),
        tx.get(inventoryRef),
      ]);
      if (!userSnap.exists) {
        throw new HttpsError("failed-precondition", "Profile missing.");
      }
      const balance = intOf(userSnap.get("stars"), 0);
      if (balance < item.priceStars) {
        throw new HttpsError("resource-exhausted", "Not enough stars.");
      }

      const inventoryUpdate: Record<string, unknown> = {
        itemId,
        qty: FieldValue.increment(item.grantQty),
        type: item.type,
      };
      if (!inventorySnap.exists) {
        inventoryUpdate["firstAcquiredAt"] = FieldValue.serverTimestamp();
      }
      tx.update(userRef, {
        stars: FieldValue.increment(-item.priceStars),
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(inventoryRef, inventoryUpdate, { merge: true });
      return {
        stars: balance - item.priceStars,
        quantity: intOf(inventorySnap.get("qty"), 0) + item.grantQty,
      };
    });
  },
);

/** Deduplicated hint spend; tier prices are fixed by the server. */
export const spendHintStars = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 20 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const requestId = strOf(request.data?.requestId);
    const levelId = strOf(request.data?.levelId);
    const questionId = strOf(request.data?.questionId);
    const tierIndex = asInt(request.data?.tierIndex);
    if (!/^[A-Za-z0-9_-]{16,128}$/.test(requestId)) {
      throw new HttpsError("invalid-argument", "Invalid hint request ID.");
    }
    if (levelId.length < 1 || levelId.length > 128 || questionId.length < 1 || questionId.length > 128) {
      throw new HttpsError("invalid-argument", "Invalid hint item identifiers.");
    }
    if (tierIndex === null || tierIndex < 0 || tierIndex >= HINT_TIER_COSTS.length) {
      throw new HttpsError("invalid-argument", "Invalid hint tier.");
    }
    const cost = HINT_TIER_COSTS[tierIndex];
    const userRef = db.collection("users").doc(uid);
    const claimRef = userRef.collection("hintClaims").doc(requestId);

    return db.runTransaction(async (tx) => {
      const [userSnap, claimSnap] = await Promise.all([
        tx.get(userRef),
        tx.get(claimRef),
      ]);
      if (!userSnap.exists) {
        throw new HttpsError("failed-precondition", "Profile missing.");
      }
      const balance = intOf(userSnap.get("stars"), 0);
      if (claimSnap.exists) {
        if (
          intOf(claimSnap.get("tierIndex"), -1) !== tierIndex ||
          strOf(claimSnap.get("levelId")) !== levelId ||
          strOf(claimSnap.get("questionId")) !== questionId
        ) {
          throw new HttpsError("invalid-argument", "Hint request ID was reused for another hint.");
        }
        return { spent: false, alreadyClaimed: true, stars: balance };
      }
      if (balance < cost) {
        throw new HttpsError("resource-exhausted", "Not enough stars.");
      }
      tx.create(claimRef, {
        levelId,
        questionId,
        tierIndex,
        cost,
        claimedAt: FieldValue.serverTimestamp(),
      });
      tx.update(userRef, {
        stars: FieldValue.increment(-cost),
        updatedAt: FieldValue.serverTimestamp(),
      });
      return { spent: true, alreadyClaimed: false, stars: balance - cost };
    });
  },
);

/** Verifies the server-visible milestone and grants a fixed reward exactly once. */
export const claimAchievementReward = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 20 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const achievementId = strOf(request.data?.achievementId);
    const achievement = Object.prototype.hasOwnProperty.call(
      ACHIEVEMENT_ECONOMY_CATALOG,
      achievementId,
    )
      ? ACHIEVEMENT_ECONOMY_CATALOG[achievementId]
      : undefined;
    if (!achievement) {
      throw new HttpsError("invalid-argument", "Unknown achievement.");
    }

    const userRef = db.collection("users").doc(uid);
    return db.runTransaction(async (tx) => {
      const userSnap = await tx.get(userRef);
      if (!userSnap.exists) {
        throw new HttpsError("failed-precondition", "Profile missing.");
      }
      const held = userSnap.get("achievements");
      const achievements = Array.isArray(held)
        ? held.filter((value): value is string => typeof value === "string")
        : [];
      const totalStars = intOf(userSnap.get("stars"), 0);
      if (achievements.includes(achievementId)) {
        return { claimed: false, alreadyClaimed: true, starsAwarded: 0, totalStars };
      }

      const rawStats = userSnap.get("stats");
      const stats = typeof rawStats === "object" && rawStats !== null
        ? (rawStats as Record<string, unknown>)
        : {};
      let value = 0;
      switch (achievement.conditionType) {
        case "lessons_completed":
          value = intOf(stats["lessonsCompleted"], 0);
          break;
        case "streak_days":
          value = intOf(userSnap.get("streakCurrent"), 0);
          break;
        case "xp_total":
          value = intOf(userSnap.get("xpTotal"), 0);
          break;
        case "perfect_tests":
          value = intOf(stats["perfectTests"], 0);
          break;
        case "games_played":
          value = intOf(stats["gamesPlayed"], 0);
          break;
        case "stories_completed":
          value = intOf(stats["storiesCompleted"], 0);
          break;
        case "vocab_learned":
          value = intOf(stats["vocabLearned"], 0);
          break;
      }
      if (value < achievement.threshold) {
        throw new HttpsError("failed-precondition", "Achievement requirement not met yet.");
      }

      tx.update(userRef, {
        achievements: [...achievements, achievementId],
        stars: FieldValue.increment(achievement.starsReward),
        updatedAt: FieldValue.serverTimestamp(),
      });
      return {
        claimed: true,
        alreadyClaimed: false,
        starsAwarded: achievement.starsReward,
        totalStars: totalStars + achievement.starsReward,
      };
    });
  },
);

/** Marks catalog vocabulary words and updates the lifetime counter atomically. */
export const markVocabularyLearned = onCall(
  { region: "us-central1", memory: "256MiB", timeoutSeconds: 30 },
  async (request: CallableRequest<Record<string, unknown>>) => {
    const uid = requireCallableUid(request);
    const rawWordIds = request.data?.wordIds;
    if (!Array.isArray(rawWordIds) || rawWordIds.length < 1 || rawWordIds.length > 20) {
      throw new HttpsError("invalid-argument", "Provide between 1 and 20 vocabulary IDs.");
    }
    const wordIds = [...new Set(rawWordIds.map(strOf))];
    if (
      wordIds.length < 1 ||
      wordIds.some((wordId) => !VOCABULARY_WORD_IDS.has(wordId))
    ) {
      throw new HttpsError("invalid-argument", "Vocabulary catalog contains an unknown ID.");
    }

    const userRef = db.collection("users").doc(uid);
    return db.runTransaction(async (tx) => {
      const userSnap = await tx.get(userRef);
      if (!userSnap.exists) {
        throw new HttpsError("failed-precondition", "Profile missing.");
      }
      const snapshots = await Promise.all(wordIds.map(async (wordId) => {
        const historyRef = userRef.collection("vocabLearnedHistory").doc(wordId);
        const vocabRef = userRef.collection("vocab").doc(wordId);
        const [historySnap, vocabSnap] = await Promise.all([
          tx.get(historyRef),
          tx.get(vocabRef),
        ]);
        return { wordId, historyRef, vocabRef, historySnap, vocabSnap };
      }));

      let newCount = 0;
      for (const row of snapshots) {
        if (!row.historySnap.exists) {
          newCount += 1;
          tx.create(row.historyRef, {
            wordId: row.wordId,
            firstLearnedAt: FieldValue.serverTimestamp(),
          });
        }
        if (!row.vocabSnap.exists) {
          tx.set(row.vocabRef, {
            wordId: row.wordId,
            learnedAt: FieldValue.serverTimestamp(),
          });
        }
      }
      if (newCount > 0) {
        tx.update(userRef, {
          "stats.vocabLearned": FieldValue.increment(newCount),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
      return { newCount };
    });
  },
);

// =============================================================================
// 7) deleteUserAccount — authenticated, permanent account/data deletion.
// =============================================================================

/**
 * Deletes the caller's Firebase Auth account and all app-owned data. The UID
 * always comes from the verified callable context; callers cannot select a
 * different user's account.
 */
export const deleteUserAccount = onCall(
  { region: "us-central1", memory: "512MiB", timeoutSeconds: 540 },
  async (
    request: CallableRequest<Record<string, unknown>>,
  ): Promise<{ deleted: boolean }> => {
    const auth = request.auth;
    if (!auth) {
      throw new HttpsError("unauthenticated", "Sign-in required to delete this account.");
    }

    const uid = auth.uid;
    const userRef = db.collection("users").doc(uid);

    // Delete every user-owned subcollection recursively before deleting profile.
    for (const collection of await userRef.listCollections()) {
      await db.recursiveDelete(collection);
    }
    await userRef.delete();

    // Remove legacy AdMob deduplication records.
    const rewardRef = db.collection("adRewardDeduplication").doc(uid);
    for (const collection of await rewardRef.listCollections()) {
      await db.recursiveDelete(collection);
    }
    await rewardRef.delete();

    // SSV sessions and globally idempotent transaction records are UID-indexed
    // top-level documents, so remove them explicitly as part of account deletion.
    const [rewardSessions, rewardTransactions] = await Promise.all([
      db.collection("adRewardSessions").where("uid", "==", uid).get(),
      db.collection("adRewardTransactions").where("uid", "==", uid).get(),
    ]);
    if (!rewardSessions.empty || !rewardTransactions.empty) {
      const writer = db.bulkWriter();
      for (const row of rewardSessions.docs) writer.delete(row.ref);
      for (const row of rewardTransactions.docs) writer.delete(row.ref);
      await writer.close();
    }

    // Entries live in subcollections whose week-parent documents may not exist,
    // so query the collection group by its server-written uid field.
    const leaderboardRows = await db
      .collectionGroup("entries")
      .where("uid", "==", uid)
      .get();
    if (!leaderboardRows.empty) {
      const writer = db.bulkWriter();
      for (const row of leaderboardRows.docs) writer.delete(row.ref);
      await writer.close();
    }

    // Auth deletion runs last so cleanup can be retried if an earlier operation fails.
    try {
      await admin.auth().deleteUser(uid);
    } catch (error: unknown) {
      const code =
        typeof error === "object" && error !== null && "code" in error
          ? (error as { code?: string }).code
          : undefined;
      // Idempotent retry after a lost response: Auth may already be gone.
      if (code !== "auth/user-not-found") throw error;
    }

    return { deleted: true };
  },
);
