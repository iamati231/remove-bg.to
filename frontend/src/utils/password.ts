/** Same minimum as the API, which has the last word on every rule. */
export const PASSWORD_MIN_LENGTH = 12

/** Characters as the API counts them: an emoji is one. */
export const passwordLength = (value: string) => [...value].length

const ERROR_KEYS: Record<string, string> = {
  PASSWORD_TOO_SHORT: 'auth.errorPasswordTooShort',
  PASSWORD_TOO_LONG: 'auth.errorPasswordTooLong',
  PASSWORD_TOO_COMMON: 'auth.errorPasswordTooCommon',
  PASSWORD_UNCHANGED: 'auth.errorPasswordUnchanged',
  TOO_MANY_ATTEMPTS: 'auth.errorTooManyAttempts',
}

/** Translation key for an error code the account endpoints share, if it is one. */
export const accountErrorKey = (code: string): string | undefined => ERROR_KEYS[code]
