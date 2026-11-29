import type { BodyArea, FactCategory } from '../api/types'

// Shared by the add/edit form and the facts page. The server owns the real list of values; this only gives them labels.
export const CATEGORY_OPTIONS: { value: FactCategory; label: string }[] = [
  { value: 'INJURY', label: 'Injury or pain' },
  { value: 'RESTRICTION', label: 'Restriction (something to avoid)' },
  { value: 'CONDITION', label: 'Medical condition' },
  { value: 'MEASUREMENT', label: 'Measurement' },
  { value: 'ALLERGY', label: 'Allergy' },
]

export const AREA_OPTIONS: { value: BodyArea; label: string }[] = [
  { value: 'NECK', label: 'Neck' },
  { value: 'SHOULDER', label: 'Shoulder' },
  { value: 'UPPER_BACK', label: 'Upper back' },
  { value: 'LOWER_BACK', label: 'Lower back' },
  { value: 'ELBOW', label: 'Elbow' },
  { value: 'WRIST', label: 'Wrist' },
  { value: 'HIP', label: 'Hip' },
  { value: 'KNEE', label: 'Knee' },
  { value: 'ANKLE', label: 'Ankle' },
  { value: 'GENERAL', label: 'General / not sure' },
]
