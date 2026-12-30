import { describe, expect, it } from 'vitest'
import { matchingPeople, openMentionAt, splitMentions } from './mentions'

describe('openMentionAt', () => {
  it('finds the name being typed in front of the cursor', () => {
    expect(openMentionAt('Hi @Ro', 6)).toEqual({ start: 3, query: 'Ro' })
    expect(openMentionAt('@', 1)).toEqual({ start: 0, query: '' })
    expect(openMentionAt('(@Rosa Li) later', 9)).toEqual({ start: 1, query: 'Rosa Li' })
  })

  it('ignores addresses, a lone @ and what comes long after it', () => {
    expect(openMentionAt('mail me@example', 15)).toBeNull()
    expect(openMentionAt('a @ b', 5)).toBeNull()
    expect(openMentionAt('@Rosa\nnext line', 12)).toBeNull()
    expect(openMentionAt(`@${'x'.repeat(41)}`, 42)).toBeNull()
    expect(openMentionAt('no sign', 7)).toBeNull()
  })
})

it('offers people by any part of their name', () => {
  const people = [{ fullName: 'Rosa Lind' }, { fullName: 'Tom Berg' }, { fullName: 'Linus Ek' }]
  expect(matchingPeople(people, 'li').map((p) => p.fullName)).toEqual(['Rosa Lind', 'Linus Ek'])
  expect(matchingPeople(people, 'rosa l').map((p) => p.fullName)).toEqual(['Rosa Lind'])
  expect(matchingPeople(people, '', 2)).toHaveLength(2)
  expect(matchingPeople(people, 'osa')).toEqual([])
})

describe('splitMentions', () => {
  const mentioned = (body: string, names: string[]) => splitMentions(body, names).filter((p) => p.mention).map((p) => p.text)

  it('separates the names from the rest and loses nothing', () => {
    const body = 'Hi @Rosa Lind, ask @tom berg.\nThanks'
    expect(mentioned(body, ['Rosa Lind', 'tom berg'])).toEqual(['@Rosa Lind', '@tom berg'])
    expect(splitMentions(body, ['Rosa Lind']).map((p) => p.text).join('')).toBe(body)
    expect(splitMentions(body, [])).toEqual([{ text: body, mention: false }])
  })

  it('takes the longest name, whole names only, and no special characters', () => {
    expect(mentioned('@Ann Lee @Ann', ['Ann', 'Ann Lee'])).toEqual(['@Ann Lee', '@Ann'])
    expect(mentioned('@Annika', ['Ann'])).toEqual([])
    expect(mentioned('@A. (B) and @AxB', ['A. (B)'])).toEqual(['@A. (B)'])
  })
})
