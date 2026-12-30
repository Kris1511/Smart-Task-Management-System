/** An "@" and the beginning of a name in front of the cursor. */
export interface OpenMention {
  /** Position of the "@". */
  start: number
  query: string
}

/** Longer texts after an "@" are no name being typed. */
const MAX_QUERY = 40

export function openMentionAt(text: string, cursor: number): OpenMention | null {
  const before = text.slice(0, cursor)
  const start = before.lastIndexOf('@')
  if (start < 0) return null
  // "mail@example" is an address, not a mention.
  if (start > 0 && /[\p{L}\p{N}]/u.test(before[start - 1])) return null
  const query = before.slice(start + 1)
  if (query.length > MAX_QUERY || query.includes('\n') || query.startsWith(' ')) return null
  return { start, query }
}

/** People with a name part that starts with what was typed, e.g. "li" → "Rosa Lind". */
export function matchingPeople<T extends { fullName: string }>(people: T[], query: string, limit = 6): T[] {
  const wanted = query.toLocaleLowerCase()
  return people
    .filter(({ fullName }) => {
      const name = fullName.toLocaleLowerCase()
      return name.startsWith(wanted) || name.split(/\s+/).some((part) => part.startsWith(wanted))
    })
    .slice(0, limit)
}

/** Splits a comment so that the names in it can be shown differently from the rest. */
export function splitMentions(body: string, names: string[]): { text: string; mention: boolean }[] {
  if (names.length === 0) return [{ text: body, mention: false }]
  // The longest first: "@Ann Lee" must not end after "@Ann".
  const pattern = [...new Set(names)]
    .sort((a, b) => b.length - a.length)
    .map((name) => name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'))
    .join('|')
  return body
    .split(new RegExp(`(@(?:${pattern}))(?![\\p{L}\\p{N}])`, 'iu'))
    .map((text, index) => ({ text, mention: index % 2 === 1 }))
    .filter((part) => part.text !== '')
}
