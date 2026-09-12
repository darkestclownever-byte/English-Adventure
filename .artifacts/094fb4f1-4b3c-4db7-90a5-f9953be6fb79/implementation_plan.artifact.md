# Play Billing Library 9.1.0 Integration for English Adventure

## Background

The app currently has **no Play Billing Library dependency**. It uses a virtual "star" economy managed entirely in Firestore (`ShopRepository.purchase()` decrements stars and increments inventory). The task is to add **real Google Play In-App Purchases (IAP)** using **PBL 9.1.0 (latest stable)** alongside the existing virtual currency system.

This enables two purchase paths:
1. **Virtual currency (stars)** — existing flow, unchanged
2. **Real money (IAP)** — new flow using PBL 9.1.0

---

## User Review Required

> [!IMPORTANT]
> **Google Play Console Configuration Required**
> Before testing, you must:
> 1. Create one-time products in Play Console (matching `ShopItemDef.id` values)
> 2. Set up license testers for internal testing
> 3. Configure product prices in each target market
> 4. Enable "Pending purchases" support for one-time products

> [!NOTE]
> **Dual Economy Design Decision**
> The existing star-based shop will remain for users who earn stars through gameplay. Real-money IAP products will be offered as an **alternative purchase path** (e.g., "Buy 500 Stars for $4.99" or direct item unlocks). Both paths ultimately grant the same inventory items.

---

## Open Questions

> [!WARNING]
> **Product ID Mapping**
> The current `ShopItemDef.id` values (e.g., `"hint_pack_small"`, `"avatar_panda"`) must match Play Console product IDs. Confirm the mapping strategy:
> - Option A: Use identical IDs (simplest, recommended)
> - Option B: Add a separate `productId` field to `ShopItemDef`

> [!WARNING]
> **Consumable vs Non-Consumable**
> Current item types: `hint_pack` (consumable), `avatar` (non-consumable), `pet` (non-consumable).
> Confirm this classification matches Play Console configuration.

---

## Proposed Changes

### [MODIFY] `gradle/libs.versions.toml`
Add PBL 9.1.0 version and library entries.

### [MODIFY] `app/build.gradle.kts`
Add `billing` and `billing-ktx` dependencies.

### [NEW] `app/src/main/java/com/ultrahacker/englishadventure/billing/BillingClientWrapper.kt`
Singleton wrapper around `BillingClient` with:
- Auto-reconnection enabled (PBL 8+ feature)
- Pending purchases enabled for one-time products
- Coroutine extensions for query/launch/acknowledge/consume
- `PurchasesUpdatedListener` forwarding to a `MutableStateFlow`

### [NEW] `app/src/main/java/com/ultrahacker/englishadventure/billing/ProductDetailsMapper.kt`
Maps `ProductDetails` → `ShopItemDef` (price, title, description, offer tokens).

### [NEW] `app/src/main/java/com/ultrahacker/englishadventure/billing/PurchaseVerifier.kt`
- Local signature verification (optional, defense-in-depth)
- Server-side verification endpoint placeholder (Cloud Function / Firestore callable)

### [MODIFY] `app/src/main/java/com/ultrahacker/englishadventure/data/repo/ShopRepository.kt`
- Add `queryProductDetails(productIds: List<String>): Result<List<ProductDetails>>`
- Add `launchPurchaseFlow(activity: Activity, productDetails: ProductDetails, offerToken: String): BillingResult`
- Add `acknowledgePurchase(purchaseToken: String)` / `consumePurchase(purchaseToken: String)`
- Add `observePurchases(): Flow<List<Purchase>>` for ownership sync
- Keep existing `purchase(uid, item)` for virtual currency path

### [MODIFY] `app/src/main/java/com/ultrahacker/englishadventure/di/AppContainer.kt`
- Provide `BillingClientWrapper` singleton
- Wire into `ShopRepository`

### [MODIFY] `app/src/main/java/com/ultrahacker/englishadventure/ui/screens/shop/ShopScreen.kt`
- Add "Real Money" section or toggle in UI
- Show localized price from `ProductDetails.oneTimePurchaseOfferDetails[0].formattedPrice`
- On buy click: call `viewModel.buyWithRealMoney(item)` → launches billing flow
- Handle `PURCHASED` → acknowledge/consume → sync inventory → show confetti
- Handle `PENDING` → show "Payment pending" toast
- Handle errors with user-friendly messages (use `BillingResult` debug message for logging only)

### [MODIFY] `app/src/main/java/com/ultrahacker/englishadventure/ui/screens/shop/ShopViewModel.kt`
- Add `productDetails: StateFlow<Map<String, ProductDetails>>`
- Add `buyWithRealMoney(item: ShopItemDef, onResult: (String?) -> Unit)`
- Launch billing flow on UI thread, handle result in `PurchasesUpdatedListener`

### [NEW] `app/src/main/java/com/ultrahacker/englishadventure/billing/BillingTestUtils.kt` (debug only)
- Helper to reset billing state, simulate purchases (for UI tests)

---

## Verification Plan

### Automated Tests
```bash
./gradlew test                    # Unit tests
./gradlew connectedAndroidTest   # Instrumented tests (if device connected)
```

### Manual Verification
1. **Clean build**: `./gradlew clean assembleDebug`
2. **Deploy to device** with Play Store access
3. **Test with license tester account**:
   - Query products → verify localized prices appear
   - Purchase consumable (hint pack) → verify consumption + inventory increment
   - Purchase non-consumable (avatar) → verify acknowledgement + owned state
   - Test pending purchase flow (use "Slow test card" in license tester)
   - Test cancellation → verify no inventory granted
   - Test restore purchases (reinstall app) → verify `observePurchases()` syncs ownership
4. **Verify no crashes** on:
   - Network loss during purchase
   - Play Store updates mid-flow
   - Device rotation during billing flow

### Success Criteria
- [ ] `compileSdk 35+` satisfied (already 37)
- [ ] `minSdk 23+` satisfied (already 26)
- [ ] PBL 9.1.0 dependencies resolve
- [ ] `BillingClient` connects with auto-reconnection
- [ ] `queryProductDetails` returns `ProductDetails` with offers
- [ ] `launchBillingFlow` shows Play purchase sheet
- [ ] `onPurchasesUpdated` receives `Purchase` with `PURCHASED` state
- [ ] `acknowledgePurchase` / `consumePurchase` succeed
- [ ] Inventory syncs to Firestore after real purchase
- [ ] Existing star-based purchases still work unchanged
- [ ] No lint errors, no deprecated API usage