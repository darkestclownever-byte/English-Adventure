const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "../..");
const assets = path.join(root, "app/src/main/assets/content");
const {
  GAME_QUESTION_COUNTS,
  LEVEL_REWARD_CATALOG,
  STORY_QUESTION_COUNTS,
} = require("../lib/rewardCatalog.js");
const {
  ACHIEVEMENT_ECONOMY_CATALOG,
  DAILY_REWARD_PAIRS,
  HINT_TIER_COSTS,
  SHOP_ECONOMY_CATALOG,
} = require("../lib/economyCatalog.js");
const { VOCABULARY_WORD_IDS } = require("../lib/vocabularyCatalog.js");

function readJson(relativePath) {
  return JSON.parse(fs.readFileSync(path.join(assets, relativePath), "utf8"));
}
function sortedKeys(value) {
  return Object.keys(value).sort();
}

const levels = {};
for (const filename of fs.readdirSync(assets).filter((name) => /^world_\d+\.json$/.test(name))) {
  const world = readJson(filename);
  for (const lesson of world.lessons ?? []) {
    levels[lesson.id] = {
      isBoss: lesson.kind === "boss",
      totalQuestions: (lesson.questions ?? []).length,
    };
  }
}
assert.deepEqual(sortedKeys(LEVEL_REWARD_CATALOG), sortedKeys(levels), "level IDs differ from Android assets");
for (const [id, metadata] of Object.entries(levels)) {
  assert.deepEqual(LEVEL_REWARD_CATALOG[id], metadata, `reward metadata differs for ${id}`);
}

const stories = {};
for (const story of readJson("stories/stories.json")) {
  stories[story.id] = (story.steps ?? []).filter(
    (step) => step.type === "question" && step.question != null,
  ).length;
}
assert.deepEqual(sortedKeys(STORY_QUESTION_COUNTS), sortedKeys(stories), "story IDs differ from Android assets");
for (const [id, count] of Object.entries(stories)) {
  assert.equal(STORY_QUESTION_COUNTS[id], count, `question count differs for ${id}`);
}

const shop = Object.fromEntries(
  readJson("shop_items.json").map((item) => [item.id, {
    priceStars: item.priceStars,
    grantQty: item.grantQty,
    type: item.type,
  }]),
);
assert.deepEqual(sortedKeys(SHOP_ECONOMY_CATALOG), sortedKeys(shop), "shop IDs differ from Android assets");
for (const [id, item] of Object.entries(shop)) {
  assert.deepEqual(SHOP_ECONOMY_CATALOG[id], item, `shop configuration differs for ${id}`);
}

const achievements = Object.fromEntries(
  readJson("achievements.json").map((item) => [item.id, {
    conditionType: item.conditionType,
    threshold: item.threshold,
    starsReward: item.starsReward,
  }]),
);
assert.deepEqual(sortedKeys(ACHIEVEMENT_ECONOMY_CATALOG), sortedKeys(achievements), "achievement IDs differ from Android assets");
for (const [id, item] of Object.entries(achievements)) {
  assert.deepEqual(ACHIEVEMENT_ECONOMY_CATALOG[id], item, `achievement configuration differs for ${id}`);
}

const vocabularyIds = new Set(readJson("vocabulary/vocab.json").map((word) => word.id));
assert.deepEqual([...VOCABULARY_WORD_IDS].sort(), [...vocabularyIds].sort(), "vocabulary IDs differ from Android assets");

assert.deepEqual(HINT_TIER_COSTS, [5, 10, 20], "hint prices must match QuizViewModel");
assert.deepEqual([...DAILY_REWARD_PAIRS].sort(), ["100:3", "120:4", "150:5", "80:3"], "daily rewards must match ChallengeRepository");
assert.deepEqual(GAME_QUESTION_COUNTS, {
  game_grammar_battle: 8,
  game_sentence_builder: 6,
  game_word_catcher: 10,
}, "game counts must match the bundled implementations");

console.log(
  `Catalogs match Android assets: ${Object.keys(levels).length} levels, ` +
  `${Object.keys(stories).length} stories, ${Object.keys(shop).length} shop items, ` +
  `${Object.keys(achievements).length} achievements, ${vocabularyIds.size} vocabulary words.`,
);
