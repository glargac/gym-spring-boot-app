// Mirrors the backend DTOs (records in com.wellness.*). A string-literal union is the TypeScript
// counterpart of a Java enum: it exists only at compile time, so there is no runtime cost.

export type Role = 'ADMIN' | 'USER'
export type Sex = 'MALE' | 'FEMALE' | 'OTHER'
export type ActivityLevel = 'SEDENTARY' | 'LIGHT' | 'MODERATE' | 'ACTIVE'
export type BmiCategory = 'UNDERWEIGHT' | 'NORMAL' | 'OVERWEIGHT' | 'OBESE'

export interface TokenResponse {
  accessToken: string
  tokenType: string
  expiresInSeconds: number
}

export interface RegisterRequest {
  email: string
  password: string
  fullName: string
  birthDate: string // ISO date, yyyy-MM-dd
  sex: Sex
  heightCm: number
  weightKg: number
  activityLevel: ActivityLevel
}

export interface UserResponse {
  id: number
  email: string
  fullName: string
  role: Role
}

export interface Goal {
  code: string
  name: string
  description: string | null
}

export interface DietType {
  code: string
  name: string
  description: string | null
}

export interface TrainingLocation {
  code: string
  name: string
}

export interface PreferencesRequest {
  goalCode: string
  locationCode: string
  dietTypeCode: string
  daysPerWeek: number
  hoursPerDay: number
  excludedFoods: string | null
}

export interface PreferencesResponse extends PreferencesRequest {
  userId: number
}

export interface HealthMetrics {
  bmi: number
  category: BmiCategory
  bmr: number
  tdee: number
  advice: string
}

export interface ExerciseView {
  name: string
  sets: number
  reps: string
}

export interface DayView {
  dayIndex: number
  focus: string
  exercises: ExerciseView[]
}

/** An exercise taken out of the plan because of a fact the user confirmed, with the reasons in plain words. */
export interface RemovedExercise {
  dayIndex: number
  name: string
  reasons: string[]
}

export interface WorkoutView {
  name: string
  matchedBy: string
  daysPerWeek: number
  days: DayView[]
  removed: RemovedExercise[]
}

export interface MealView {
  type: string
  description: string
  kcal: number
}

export interface MealPlanView {
  name: string
  kcalAdjust: number
  totalKcal: number
  portionFactor: number
  meals: MealView[]
}

/** workout / mealPlan / targetKcal are null when the backend has nothing suitable; "notes" explains why. */
export interface Recommendation {
  metrics: HealthMetrics
  targetKcal: number | null
  workout: WorkoutView | null
  mealPlan: MealPlanView | null
  notes: string[]
}

// ---------------------------------------------------------------------------------------------
// Admin API (/api/admin/**). Requests and responses differ slightly: the meal request calls the
// field "mealType" while the response calls it "type", mirroring the backend records exactly.
// ---------------------------------------------------------------------------------------------

export type MealType = 'BREAKFAST' | 'LUNCH' | 'SNACK' | 'DINNER'
export type CatalogResource = 'goals' | 'diet-types' | 'training-locations'

/** One row of any catalog. Training locations have no description. */
export interface CatalogItem {
  code: string
  name: string
  description?: string | null
}

export interface CatalogItemRequest {
  name: string
  description: string | null
}

export interface WorkoutTemplateRequest {
  goalCode: string
  locationCode: string
  daysPerWeek: number
  name: string
  days: DayView[] // same shape the user-facing plan uses: dayIndex, focus, exercises
}

export interface WorkoutTemplateAdmin extends WorkoutTemplateRequest {
  id: number
}

export interface MealRequest {
  mealType: MealType
  description: string
  kcal: number
}

export interface MealPlanRequest {
  goalCode: string
  dietTypeCode: string
  kcalAdjust: number
  name: string
  meals: MealRequest[]
}

export interface MealPlanAdmin {
  id: number
  goalCode: string
  dietTypeCode: string
  kcalAdjust: number
  name: string
  meals: MealView[]
}

// ---------------------------------------------------------------------------------------------
// Health documents (/api/users/{id}/health-documents, /health-consent). Owner-only on the server.
// ---------------------------------------------------------------------------------------------

export type DocumentStatus = 'PROCESSING' | 'TEXT_EXTRACTED' | 'FAILED'

export interface ConsentStatus {
  granted: boolean
  grantedAt: string | null
  revokedAt: string | null
}

export interface HealthDocumentSummary {
  id: number
  filename: string
  sizeBytes: number
  status: DocumentStatus
  errorMessage: string | null
  uploadedAt: string | null
  characters: number
}

export interface HealthDocumentDetail {
  summary: HealthDocumentSummary
  extractedText: string | null
}

// ---------------------------------------------------------------------------------------------
// Health facts (/api/users/{id}/health-facts). Owner-only. Only CONFIRMED facts may ever affect a plan.
// ---------------------------------------------------------------------------------------------

export type FactCategory = 'INJURY' | 'CONDITION' | 'MEASUREMENT' | 'ALLERGY' | 'RESTRICTION'
export type FactStatus = 'PROPOSED' | 'CONFIRMED' | 'REJECTED'
export type FactSource = 'EXTRACTED' | 'MANUAL'
export type BodyArea =
  | 'NECK'
  | 'SHOULDER'
  | 'UPPER_BACK'
  | 'LOWER_BACK'
  | 'ELBOW'
  | 'WRIST'
  | 'HIP'
  | 'KNEE'
  | 'ANKLE'
  | 'GENERAL'

export interface HealthFact {
  id: number
  documentId: number | null
  documentFilename: string | null
  source: FactSource
  category: FactCategory
  bodyArea: BodyArea | null
  bodyAreaName: string | null
  label: string
  detail: string | null
  status: FactStatus
  createdAt: string
}

export interface FactRequest {
  category: FactCategory
  bodyArea: BodyArea | null
  label: string
  detail: string | null
}

// ---------------------------------------------------------------------------------------------
// AI explanation (/api/users/{id}/ai-consent and /recommendation/explanation). Owner-only.
// ---------------------------------------------------------------------------------------------

export interface Explanation {
  text: string
  /** AI = written by a language model and approved by the server's checks; TEMPLATE = written by plain code. */
  source: 'AI' | 'TEMPLATE'
  model: string | null
  /** Why a TEMPLATE was used. Null for AI. */
  note: string | null
  disclaimer: string
  /** Titles of the guidelines given to the model (empty for TEMPLATE). */
  sources: string[]
}

// ---- nutrition guidelines (admin, "postgres" profile only) ----
export interface GuidelineSummary {
  id: number
  title: string
  /** Null = applies to every diet. */
  dietType: string | null
  chunks: number
  createdAt: string
}

export interface GuidelineMatch {
  documentId: number
  title: string
  chunkIndex: number
  content: string
  /** Cosine similarity: 1 = same direction, 0 = unrelated. */
  similarity: number
}

export interface GuidelineSearchResult {
  minSimilarity: number
  matches: GuidelineMatch[]
}
