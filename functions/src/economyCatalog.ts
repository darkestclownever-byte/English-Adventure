/**
 * Server-owned economy catalog mirrored from app/src/main/assets/content.
 * Keep these allow-lists and prices synchronized with the Android assets.
 */
export interface ShopItemEconomy {
  readonly priceStars: number;
  readonly grantQty: number;
  readonly type: "hint_pack" | "avatar" | "pet";
}

export const SHOP_ECONOMY_CATALOG: Readonly<Record<string, ShopItemEconomy>> = {
  hints_small: { priceStars: 25, grantQty: 3, type: "hint_pack" },
  hints_medium: { priceStars: 50, grantQty: 7, type: "hint_pack" },
  hints_mega: { priceStars: 90, grantQty: 15, type: "hint_pack" },
  avatar_panda: { priceStars: 120, grantQty: 1, type: "avatar" },
  avatar_unicorn: { priceStars: 200, grantQty: 1, type: "avatar" },
  avatar_dragon: { priceStars: 300, grantQty: 1, type: "avatar" },
  pet_cat: { priceStars: 80, grantQty: 1, type: "pet" },
  pet_parrot: { priceStars: 150, grantQty: 1, type: "pet" },
};

export interface AchievementEconomy {
  readonly conditionType:
    | "lessons_completed"
    | "streak_days"
    | "xp_total"
    | "perfect_tests"
    | "games_played"
    | "stories_completed"
    | "vocab_learned";
  readonly threshold: number;
  readonly starsReward: number;
}

export const ACHIEVEMENT_ECONOMY_CATALOG: Readonly<Record<string, AchievementEconomy>> = {
  first_lesson: { conditionType: "lessons_completed", threshold: 1, starsReward: 5 },
  ten_levels: { conditionType: "lessons_completed", threshold: 10, starsReward: 10 },
  fifty_lessons: { conditionType: "lessons_completed", threshold: 50, starsReward: 25 },
  grammar_master: { conditionType: "lessons_completed", threshold: 30, starsReward: 20 },
  vocab_master: { conditionType: "vocab_learned", threshold: 150, starsReward: 30 },
  perfect_score: { conditionType: "perfect_tests", threshold: 1, starsReward: 10 },
  quiz_whiz: { conditionType: "perfect_tests", threshold: 10, starsReward: 25 },
  streak_week: { conditionType: "streak_days", threshold: 7, starsReward: 15 },
  streak_month: { conditionType: "streak_days", threshold: 30, starsReward: 50 },
  xp_explorer: { conditionType: "xp_total", threshold: 1000, starsReward: 15 },
  xp_champion: { conditionType: "xp_total", threshold: 5000, starsReward: 40 },
  games_master: { conditionType: "games_played", threshold: 25, starsReward: 20 },
  story_master: { conditionType: "stories_completed", threshold: 4, starsReward: 20 },
  tense_keeper: { conditionType: "lessons_completed", threshold: 15, starsReward: 20 },
  star_collector: { conditionType: "xp_total", threshold: 2000, starsReward: 10 },
};

/** Hint tier prices are indexes 0, 1, and 2 in QuizViewModel.HINT_COSTS. */
export const HINT_TIER_COSTS: readonly number[] = [5, 10, 20];

/** Daily challenges in the Android generator use only these reward pairs. */
export const DAILY_REWARD_PAIRS: ReadonlySet<string> = new Set([
  "80:3",
  "100:3",
  "120:4",
  "150:5",
]);
