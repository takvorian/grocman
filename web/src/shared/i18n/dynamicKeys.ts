import {
  PERMISSIONS, type ActionResponse, type BookingTypeResponse, type ConversionResponse, type ConversionStepResponse, type ImportCountsResponse,
  type ImportMessageResponse, type ImportRunRequest, type ImportRunResponse, type ImportStageResponse, type JournalRowResponse,
  type KeyTypeResponse, type LabelFormatResponse, type LocationResponse, type LookupSourceResponse,
  type MailReachResponse, type MergeRequest,
  type NotificationResponse, type NutritionWarningResponse,
  type PermissionAreaResponse, type PermissionEntryResponse, type ProductPriceResponse, type ProductResponse,
  type ProviderPathResponse, type ProviderTestResponse, type StatusCountResponse, type SuggestedNutritionResponse,
  type TextResponse, type TransitionResponse, type UnitResponse,
} from '@/api';
import type { TextKey } from './textKey';

/** The areas of the permission matrix (W24.3, D22 e), in the order of `GET /permissions`. */
const PERMISSION_AREAS = [
  'STOCK', 'SHOPPING', 'INVENTORY', 'RECIPE', 'MEALPLAN', 'MASTERDATA', 'KEYS', 'JOURNAL', 'SETTINGS', 'USER',
] as const satisfies readonly PermissionAreaResponse['area'][];
/** The kinds of the permission matrix (W24.3, D22 e). */
const PERMISSION_KINDS = ['READ', 'BOOK', 'REVERSE', 'WRITE', 'ADMIN'] as const satisfies
  readonly PermissionEntryResponse['kind'][];

type MissingArea = Exclude<PermissionAreaResponse['area'], (typeof PERMISSION_AREAS)[number]>;
type MissingKind = Exclude<PermissionEntryResponse['kind'], (typeof PERMISSION_KINDS)[number]>;
/** The type checks fail when the contract gains an area or a kind that is not listed here. */
const everyAreaListed: [MissingArea] extends [never] ? true : never = true;
const everyKindListed: [MissingKind] extends [never] ? true : never = true;
void everyAreaListed;
void everyKindListed;

/** W25.2: the status of a text in a language; the type check fails when the contract gains or loses one. */
const TEXT_STATUSES = ['DEFAULT', 'MODIFIED', 'MISSING'] as const satisfies readonly TextResponse['status'][];
type MissingTextStatus = Exclude<TextResponse['status'], (typeof TEXT_STATUSES)[number]>;
const everyTextStatusListed: [MissingTextStatus] extends [never] ? true : never = true;
void everyTextStatusListed;

/** FM-BK: every booking type once, in the order of the contract; the type check fails when the contract changes. */
export const BOOKING_TYPES = [
  'PURCHASE', 'CONSUME', 'SPOIL', 'OPEN', 'TRANSFER', 'SPLIT', 'MERGE', 'STATE_CHANGE', 'INVENTORY', 'PRODUCE', 'REVERSAL',
] as const satisfies readonly BookingTypeResponse['bookingType'][];
type MissingBookingType = Exclude<BookingTypeResponse['bookingType'], (typeof BOOKING_TYPES)[number]>;
const everyBookingTypeListed: [MissingBookingType] extends [never] ? true : never = true;
void everyBookingTypeListed;

/** FM-BK-5: where a booking comes from, in the order of the contract; the type check fails when it changes. */
export const BOOKING_SOURCES = ['WEB', 'ANDROID', 'API', 'IMPORT', 'IMPORT_STOCK', 'SYSTEM'] as const satisfies
  readonly JournalRowResponse['source'][];
type MissingBookingSource = Exclude<JournalRowResponse['source'], (typeof BOOKING_SOURCES)[number]>;
const everyBookingSourceListed: [MissingBookingSource] extends [never] ? true : never = true;
void everyBookingSourceListed;

/** FM-BK-2: what a booking belongs to; the type check fails when the contract gains or loses one. */
const BOOKING_REFERENCE_TYPES = ['RECIPE_STEP', 'COOKING', 'SHOPPING_ITEM', 'STOCKTAKING'] as const satisfies
  readonly NonNullable<JournalRowResponse['referenceType']>[];
type MissingReferenceType = Exclude<NonNullable<JournalRowResponse['referenceType']>,
  (typeof BOOKING_REFERENCE_TYPES)[number]>;
const everyReferenceTypeListed: [MissingReferenceType] extends [never] ? true : never = true;
void everyReferenceTypeListed;

/** FM-K-1, FM-K-4: what a key type is for; the type check fails when the contract gains or loses one. */
export const KEY_USAGES = ['BOOKING', 'PRODUCT'] as const satisfies readonly KeyTypeResponse['usage'][];
type MissingKeyUsage = Exclude<KeyTypeResponse['usage'], (typeof KEY_USAGES)[number]>;
const everyKeyUsageListed: [MissingKeyUsage] extends [never] ? true : never = true;
void everyKeyUsageListed;

/** W07.1: what a unit measures, in the order of the contract; the type check fails when the contract changes. */
export const UNIT_KINDS = ['WEIGHT', 'VOLUME', 'COUNT', 'PACKAGE', 'KITCHEN'] as const satisfies
  readonly UnitResponse['kind'][];
type MissingUnitKind = Exclude<UnitResponse['kind'], (typeof UNIT_KINDS)[number]>;
const everyUnitKindListed: [MissingUnitKind] extends [never] ? true : never = true;
void everyUnitKindListed;

/** FM-U-1, W07.2: where a conversion applies; the type check fails when the contract gains or loses one. */
export const CONVERSION_SCOPES = ['GLOBAL', 'PRODUCT', 'BARCODE'] as const satisfies
  readonly ConversionResponse['scope'][];
type MissingConversionScope = Exclude<ConversionResponse['scope'], (typeof CONVERSION_SCOPES)[number]>;
const everyConversionScopeListed: [MissingConversionScope] extends [never] ? true : never = true;
void everyConversionScopeListed;

/** FM-U-3, W04.3: where a step of a calculation comes from; the type check fails when the contract changes. */
const RESOLUTION_LEVELS = ['BARCODE', 'PRODUCT', 'PARENT_PRODUCT', 'GLOBAL'] as const satisfies
  readonly ConversionStepResponse['level'][];
type MissingResolutionLevel = Exclude<ConversionStepResponse['level'], (typeof RESOLUTION_LEVELS)[number]>;
const everyResolutionLevelListed: [MissingResolutionLevel] extends [never] ? true : never = true;
void everyResolutionLevelListed;

/** FM-L-1, W08.1: the types of a location; the type check fails when the contract gains or loses one. */
export const LOCATION_TYPES = ['NORMAL', 'COOLING', 'FREEZER'] as const satisfies readonly LocationResponse['type'][];
type MissingLocationType = Exclude<LocationResponse['type'], (typeof LOCATION_TYPES)[number]>;
const everyLocationTypeListed: [MissingLocationType] extends [never] ? true : never = true;
void everyLocationTypeListed;

/** W09.1: the fixed selection of symbols of an action, in the order of the contract; the type check fails when it changes. */
export const ACTION_ICONS = [
  'COOK', 'BAKE', 'FRY', 'GRILL', 'STEAM', 'BLANCH', 'FREEZE', 'THAW', 'SOAK', 'CUT', 'PEEL', 'GRATE', 'MIX', 'PORTION',
  'MARINATE', 'PICKLE', 'FERMENT', 'DRY', 'OPEN', 'OTHER',
] as const satisfies readonly ActionResponse['icon'][];
type MissingActionIcon = Exclude<ActionResponse['icon'], (typeof ACTION_ICONS)[number]>;
const everyActionIconListed: [MissingActionIcon] extends [never] ? true : never = true;
void everyActionIconListed;

/** FM-P: what a product is; the type check fails when the contract gains or loses one. */
export const PRODUCT_KINDS = ['FOOD', 'DISH'] as const satisfies readonly ProductResponse['kind'][];
type MissingProductKind = Exclude<ProductResponse['kind'], (typeof PRODUCT_KINDS)[number]>;
const everyProductKindListed: [MissingProductKind] extends [never] ? true : never = true;
void everyProductKindListed;

/** FM-P: what the due date of a product means; the type check fails when the contract gains or loses one. */
export const DUE_TYPES = ['BEST_BEFORE', 'USE_BY'] as const satisfies readonly ProductResponse['dueType'][];
type MissingDueType = Exclude<ProductResponse['dueType'], (typeof DUE_TYPES)[number]>;
const everyDueTypeListed: [MissingDueType] extends [never] ? true : never = true;
void everyDueTypeListed;

/** FM-CH-1: from when a product is to be chilled; the type check fails when the contract gains or loses one. */
export const CHILL_MODES = ['NONE', 'DAYS_BEFORE_DUE', 'DAYS_AFTER_PURCHASE'] as const satisfies
  readonly ProductResponse['chillMode'][];
type MissingChillMode = Exclude<ProductResponse['chillMode'], (typeof CHILL_MODES)[number]>;
const everyChillModeListed: [MissingChillMode] extends [never] ? true : never = true;
void everyChillModeListed;

/** FM-NU-4: the implausible nutrition values; the type check fails when the contract gains or loses one. */
const NUTRITION_WARNINGS = [
  'SATURATED_FAT_EXCEEDS_FAT', 'SUGAR_EXCEEDS_CARBOHYDRATES', 'SUM_EXCEEDS_REFERENCE',
] as const satisfies readonly NutritionWarningResponse['code'][];
type MissingNutritionWarning = Exclude<NutritionWarningResponse['code'], (typeof NUTRITION_WARNINGS)[number]>;
const everyNutritionWarningListed: [MissingNutritionWarning] extends [never] ? true : never = true;
void everyNutritionWarningListed;

/** FM-BC-2, FM-BC-6: what a barcode service can tell, in the order of the contract; the type check fails when it changes. */
export const LOOKUP_FIELDS = [
  'NAME', 'BRAND', 'CONTENT', 'CATEGORY', 'PICTURE', 'PRODUCT_PAGE', 'ENERGY_KCAL', 'ENERGY_KJ', 'FAT', 'SATURATED_FAT',
  'CARBOHYDRATES', 'SUGAR', 'FIBRE', 'PROTEIN', 'SALT',
] as const satisfies readonly ProviderPathResponse['lookupField'][];
type MissingLookupField = Exclude<ProviderPathResponse['lookupField'], (typeof LOOKUP_FIELDS)[number]>;
const everyLookupFieldListed: [MissingLookupField] extends [never] ? true : never = true;
void everyLookupFieldListed;

/** W23.3: how a barcode service answered; the type check fails when the contract gains or loses one. */
const ATTEMPT_RESULTS = ['FOUND', 'NOT_FOUND', 'OTHER_SERVICE', 'FAILED'] as const satisfies
  readonly ProviderTestResponse['result'][];
type MissingAttemptResult = Exclude<ProviderTestResponse['result'], (typeof ATTEMPT_RESULTS)[number]>;
const everyAttemptResultListed: [MissingAttemptResult] extends [never] ? true : never = true;
void everyAttemptResultListed;

/** FM-BC-3: why a barcode service gave no usable answer; the type check fails when the contract gains or loses one. */
const LOOKUP_FAILURES = [
  'TIMEOUT', 'UNREACHABLE', 'RATE_LIMITED', 'ACCESS_DENIED', 'HTTP_ERROR', 'REDIRECTED', 'TOO_LARGE', 'NOT_READABLE',
  'ADDRESS_REFUSED', 'KEY_MISSING',
] as const satisfies readonly NonNullable<ProviderTestResponse['failure']>[];
type MissingLookupFailure = Exclude<NonNullable<ProviderTestResponse['failure']>, (typeof LOOKUP_FAILURES)[number]>;
const everyLookupFailureListed: [MissingLookupFailure] extends [never] ? true : never = true;
void everyLookupFailureListed;

/** FM-NU-3: what a barcode service says its nutrition values are for; the type check fails when the contract changes. */
const STATED_REFERENCES = ['PER_100_G', 'PER_100_ML'] as const satisfies
  readonly NonNullable<SuggestedNutritionResponse['statedReference']>[];
type MissingStatedReference = Exclude<NonNullable<SuggestedNutritionResponse['statedReference']>,
  (typeof STATED_REFERENCES)[number]>;
const everyStatedReferenceListed: [MissingStatedReference] extends [never] ? true : never = true;
void everyStatedReferenceListed;

/** FM-QR-5: where the text of a label stands; the type check fails when the contract gains or loses one. */
export const LABEL_LAYOUTS = ['TEXT_BELOW', 'TEXT_BESIDE'] as const satisfies readonly LabelFormatResponse['layout'][];
type MissingLabelLayout = Exclude<LabelFormatResponse['layout'], (typeof LABEL_LAYOUTS)[number]>;
const everyLabelLayoutListed: [MissingLabelLayout] extends [never] ? true : never = true;
void everyLabelLayoutListed;

/** FM-PR-1, W04.9: where a price comes from, in the order of the contract; the type check fails when it changes. */
export const PRICE_SOURCES = ['PURCHASE', 'RECEIPT', 'MANUAL', 'IMPORT'] as const satisfies
  readonly ProductPriceResponse['source'][];
type MissingPriceSource = Exclude<ProductPriceResponse['source'], (typeof PRICE_SOURCES)[number]>;
const everyPriceSourceListed: [MissingPriceSource] extends [never] ? true : never = true;
void everyPriceSourceListed;

/** FM-ST-4: how a state change sets the due date; the type check fails when the contract gains or loses one. */
export const TRANSITION_DUE_MODES = ['KEEP', 'REPLACE', 'EARLIEST'] as const satisfies
  readonly TransitionResponse['dueMode'][];
type MissingDueMode = Exclude<TransitionResponse['dueMode'], (typeof TRANSITION_DUE_MODES)[number]>;
const everyDueModeListed: [MissingDueMode] extends [never] ? true : never = true;
void everyDueModeListed;

/** FM-BK-14: which due date a mixture gets; the type check fails when the contract gains or loses one. */
const MERGE_DUE_DATE_RULES = ['EARLIEST', 'LATEST'] as const satisfies
  readonly NonNullable<MergeRequest['dueDateRule']>[];
type MissingMergeRule = Exclude<NonNullable<MergeRequest['dueDateRule']>, (typeof MERGE_DUE_DATE_RULES)[number]>;
const everyMergeRuleListed: [MissingMergeRule] extends [never] ? true : never = true;
void everyMergeRuleListed;

/** D34 (b): what was taken over from a service; the type check fails when the contract gains or loses one. */
const LOOKUP_PARTS = ['DATA', 'PICTURE'] as const satisfies readonly LookupSourceResponse['part'][];
type MissingLookupPart = Exclude<LookupSourceResponse['part'], (typeof LOOKUP_PARTS)[number]>;
const everyLookupPartListed: [MissingLookupPart] extends [never] ? true : never = true;
void everyLookupPartListed;

/** W23.5, FM-N-2: what keeps a mail from a user, in the order of the contract; the type check fails when it changes. */
export const MAIL_OBSTACLES = [
  'USER_INACTIVE', 'NOT_A_RECIPIENT', 'ADDRESS_MISSING', 'EVENT_NOT_MAILED', 'UNSUBSCRIBED', 'NO_MAIL_SERVER', 'ADDRESS_INVALID',
] as const satisfies readonly NonNullable<MailReachResponse['obstacle']>[];
type MissingMailObstacle = Exclude<NonNullable<MailReachResponse['obstacle']>, (typeof MAIL_OBSTACLES)[number]>;
const everyMailObstacleListed: [MissingMailObstacle] extends [never] ? true : never = true;
void everyMailObstacleListed;

/** FM-S-3, FM-CH-2: the status of stock, in the order of the contract; the type check fails when it changes. */
export const STOCK_STATUSES = [
  'EXPIRED', 'EXPIRING', 'TO_CHILL', 'OPENED', 'BELOW_MIN', 'OUT_OF_STOCK',
] as const satisfies readonly StatusCountResponse['status'][];
type MissingStockStatus = Exclude<StatusCountResponse['status'], (typeof STOCK_STATUSES)[number]>;
const everyStockStatusListed: [MissingStockStatus] extends [never] ? true : never = true;
void everyStockStatusListed;

/** W26.2: what can be imported from Grocy, all of it offered; the type check fails when the contract gains or loses one. */
export const IMPORT_SCOPES = ['MASTER_DATA', 'STOCK', 'PICTURES'] as const satisfies
  readonly ImportRunRequest['scope'][number][];
type MissingImportScope = Exclude<ImportRunRequest['scope'][number], (typeof IMPORT_SCOPES)[number]>;
const everyImportScopeListed: [MissingImportScope] extends [never] ? true : never = true;
void everyImportScopeListed;

/** W26.2: what a repeated import does; the type check fails when the contract gains or loses one. */
export const IMPORT_BEHAVIOURS = ['UPDATE', 'SKIP'] as const satisfies readonly ImportRunRequest['behaviour'][];
type MissingImportBehaviour = Exclude<ImportRunRequest['behaviour'], (typeof IMPORT_BEHAVIOURS)[number]>;
const everyImportBehaviourListed: [MissingImportBehaviour] extends [never] ? true : never = true;
void everyImportBehaviourListed;

/** W26.3, FM-IMP-5: the kinds of records an import counts; the type check fails when the contract changes. */
export const IMPORT_ENTITIES = ['UNIT', 'UNIT_CONVERSION', 'LOCATION', 'STORE', 'PRODUCT_GROUP', 'PRODUCT',
  'PRODUCT_CONVERSION', 'BARCODE', 'STOCK_ENTRY', 'PICTURE'] as const satisfies
  readonly ImportCountsResponse['entity'][];
type MissingImportEntity = Exclude<ImportCountsResponse['entity'], (typeof IMPORT_ENTITIES)[number]>;
const everyImportEntityListed: [MissingImportEntity] extends [never] ? true : never = true;
void everyImportEntityListed;

/** W26.4: how much a message of an import matters, the weightiest first; the type check fails when the contract changes. */
export const IMPORT_MESSAGE_LEVELS = ['ERROR', 'WARNING', 'INFO'] as const satisfies
  readonly ImportMessageResponse['level'][];
type MissingImportMessageLevel = Exclude<ImportMessageResponse['level'], (typeof IMPORT_MESSAGE_LEVELS)[number]>;
const everyImportMessageLevelListed: [MissingImportMessageLevel] extends [never] ? true : never = true;
void everyImportMessageLevelListed;

/** W26.4: the stages of an import and how they and the run stand; the type check fails when the contract changes. */
const IMPORT_STAGES = ['BASIC_MASTER_DATA', 'PRODUCTS', 'BARCODES', 'STOCK', 'PICTURES'] as const satisfies
  readonly ImportStageResponse['stage'][];
type MissingImportStage = Exclude<ImportStageResponse['stage'], (typeof IMPORT_STAGES)[number]>;
const everyImportStageListed: [MissingImportStage] extends [never] ? true : never = true;
void everyImportStageListed;
const IMPORT_STAGE_STATUSES = ['PENDING', 'RUNNING', 'COMPLETED', 'FAILED', 'NOT_RUN', 'INTERRUPTED'] as const satisfies
  readonly ImportStageResponse['status'][];
type MissingImportStageStatus = Exclude<ImportStageResponse['status'], (typeof IMPORT_STAGE_STATUSES)[number]>;
const everyImportStageStatusListed: [MissingImportStageStatus] extends [never] ? true : never = true;
void everyImportStageStatusListed;
const IMPORT_RUN_STATUSES = ['RUNNING', 'COMPLETED', 'COMPLETED_WITH_WARNINGS', 'FAILED', 'INTERRUPTED'] as const satisfies
  readonly ImportRunResponse['status'][];
type MissingImportRunStatus = Exclude<ImportRunResponse['status'], (typeof IMPORT_RUN_STATUSES)[number]>;
const everyImportRunStatusListed: [MissingImportRunStatus] extends [never] ? true : never = true;
void everyImportRunStatusListed;
const IMPORT_SOURCES = ['GROCY', 'COOKBOOK'] as const satisfies readonly ImportRunResponse['source'][];
type MissingImportSource = Exclude<ImportRunResponse['source'], (typeof IMPORT_SOURCES)[number]>;
const everyImportSourceListed: [MissingImportSource] extends [never] ? true : never = true;
void everyImportSourceListed;

/**
 * Q-I18N-8: enums whose labels the web app shows, with all their values. Enum values are never shown raw; the label key
 * is `common.enum.<EnumName>.<VALUE>`, built only by {@link enumKey}. The key-consistency test checks every key of
 * every enum declared here, so a new enum shown in the web app is added to this table.
 */
export const DECLARED_ENUMS = {
  Permission: PERMISSIONS,
  /** `general.weekStart` (java.time.DayOfWeek). */
  DayOfWeek: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'],
  /** `general.colorScheme`, `user.colorScheme`. */
  ColorScheme: ['LIGHT', 'DARK', 'SYSTEM'],
  PermissionArea: PERMISSION_AREAS,
  PermissionKind: PERMISSION_KINDS,
  TextStatus: TEXT_STATUSES,
  BookingType: BOOKING_TYPES,
  BookingSource: BOOKING_SOURCES,
  BookingReferenceType: BOOKING_REFERENCE_TYPES,
  KeyUsage: KEY_USAGES,
  UnitKind: UNIT_KINDS,
  ConversionScope: CONVERSION_SCOPES,
  ResolutionLevel: RESOLUTION_LEVELS,
  LocationType: LOCATION_TYPES,
  ActionIcon: ACTION_ICONS,
  ProductKind: PRODUCT_KINDS,
  DueType: DUE_TYPES,
  ChillMode: CHILL_MODES,
  NutritionWarning: NUTRITION_WARNINGS,
  LookupField: LOOKUP_FIELDS,
  AttemptResult: ATTEMPT_RESULTS,
  LookupFailure: LOOKUP_FAILURES,
  StatedReference: STATED_REFERENCES,
  LabelLayout: LABEL_LAYOUTS,
  PriceSource: PRICE_SOURCES,
  TransitionDueMode: TRANSITION_DUE_MODES,
  LookupPart: LOOKUP_PARTS,
  MergeDueDateRule: MERGE_DUE_DATE_RULES,
  /** `shopping.priceHistoryPeriod`. */
  PriceHistoryPeriod: ['SIX_MONTHS', 'ONE_YEAR', 'ALL'],
  /** The events of notifications (FM-N) and `user.unsubscribedNotifications`. */
  NotificationType: ['TO_CHILL', 'EXPIRING', 'EXPIRED', 'BELOW_MIN', 'UNMAPPED_INGREDIENTS'],
  /** `notifications.toChillChannels` and the channels of the other events. */
  NotificationChannel: ['UI', 'EMAIL', 'APP'],
  /** `notifications.smtpSecurity`. */
  SmtpSecurity: ['NONE', 'STARTTLS', 'TLS'],
  MailObstacle: MAIL_OBSTACLES,
  StockStatus: STOCK_STATUSES,
  ImportScope: IMPORT_SCOPES,
  ImportBehaviour: IMPORT_BEHAVIOURS,
  ImportEntity: IMPORT_ENTITIES,
  ImportMessageLevel: IMPORT_MESSAGE_LEVELS,
  ImportStageKey: IMPORT_STAGES,
  ImportStageStatus: IMPORT_STAGE_STATUSES,
  ImportRunStatus: IMPORT_RUN_STATUSES,
  ImportSource: IMPORT_SOURCES,
} as const satisfies Record<string, readonly string[]>;

/** FM-N: the type check fails when the contract gains an event that is not listed above. */
type MissingNotificationType = Exclude<NotificationResponse['type'],
  (typeof DECLARED_ENUMS.NotificationType)[number]>;
const everyNotificationTypeListed: [MissingNotificationType] extends [never] ? true : never = true;
void everyNotificationTypeListed;

export type DeclaredEnum = keyof typeof DECLARED_ENUMS;
export type EnumValue<E extends DeclaredEnum> = (typeof DECLARED_ENUMS)[E][number];

const ENUM_KEY_PREFIX = 'common.enum';

/** The text key of an enum value: `t(enumKey('Permission', 'STOCK_READ'))`. */
export function enumKey<E extends DeclaredEnum>(enumName: E, value: EnumValue<E>): TextKey {
  return `${ENUM_KEY_PREFIX}.${enumName}.${value}` as TextKey;
}

/** Every dynamic key the web app can build; used by the key-consistency test. */
export function allDynamicKeys(): string[] {
  return Object.entries(DECLARED_ENUMS).flatMap(([enumName, values]) =>
    values.map((value) => `${ENUM_KEY_PREFIX}.${enumName}.${value}`));
}
