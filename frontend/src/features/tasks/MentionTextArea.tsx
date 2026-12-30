import { useId, useRef, useState, type KeyboardEvent } from 'react'
import { Avatar } from '../../components/ui/Avatar'
import { TextAreaField } from '../../components/ui/FormField'
import { cn } from '../../utils/cn'
import { matchingPeople, openMentionAt, type OpenMention } from './mentions'

interface Person {
  userId: number
  fullName: string
}

interface MentionTextAreaProps {
  label: string
  value: string
  onChange: (value: string) => void
  /** Whom one can mention. */
  people: Person[]
  error?: string
  autoFocus?: boolean
}

/** A text field that offers the names of `people` after an "@". The server decides who was really mentioned. */
export function MentionTextArea({ label, value, onChange, people, error, autoFocus }: MentionTextAreaProps) {
  const listId = useId()
  const box = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState<OpenMention | null>(null)
  const [active, setActive] = useState(0)
  const matches = open ? matchingPeople(people, open.query) : []
  const showing = matches.length > 0

  const look = (field: HTMLTextAreaElement) => {
    const next = field.selectionStart === field.selectionEnd ? openMentionAt(field.value, field.selectionStart) : null
    if (next?.start !== open?.start || next?.query !== open?.query) setActive(0)
    setOpen(next)
  }

  const choose = (person: Person) => {
    if (!open) return
    const field = box.current?.querySelector('textarea')
    const rest = value.slice(open.start + 1 + open.query.length)
    const inserted = `@${person.fullName}${rest.startsWith(' ') ? '' : ' '}`
    const cursor = open.start + inserted.length + (rest.startsWith(' ') ? 1 : 0)
    onChange(value.slice(0, open.start) + inserted + rest)
    setOpen(null)
    // After React has written the new text.
    requestAnimationFrame(() => {
      field?.focus()
      field?.setSelectionRange(cursor, cursor)
    })
  }

  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (!showing || event.nativeEvent.isComposing) return
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      const step = event.key === 'ArrowDown' ? 1 : matches.length - 1
      setActive((i) => (i + step) % matches.length)
    } else if (event.key === 'Enter' || event.key === 'Tab') {
      choose(matches[active])
    } else if (event.key === 'Escape') {
      setOpen(null)
    } else {
      return
    }
    event.preventDefault()
  }

  return (
    <div ref={box} className="relative">
      <TextAreaField
        label={label}
        name="comment"
        rows={3}
        maxLength={2000}
        hint="Type @ to mention someone."
        value={value}
        error={error}
        autoFocus={autoFocus}
        aria-autocomplete="list"
        aria-controls={showing ? listId : undefined}
        aria-activedescendant={showing ? `${listId}-${matches[active].userId}` : undefined}
        onChange={(e) => {
          onChange(e.target.value)
          look(e.target)
        }}
        onSelect={(e) => look(e.currentTarget)}
        onKeyDown={onKeyDown}
        onBlur={() => setOpen(null)}
      />
      {showing && (
        <ul
          id={listId}
          role="listbox"
          aria-label="People to mention"
          className="absolute inset-x-0 top-full z-20 mt-1 max-w-sm animate-pop overflow-hidden rounded-xl bg-surface p-1 shadow-2xl ring-1 ring-line"
        >
          {matches.map((person, index) => (
            <li
              key={person.userId}
              id={`${listId}-${person.userId}`}
              role="option"
              aria-selected={index === active}
              // The field must keep the focus, so act before it is lost.
              onMouseDown={(e) => {
                e.preventDefault()
                choose(person)
              }}
              onMouseEnter={() => setActive(index)}
              className={cn('flex cursor-pointer items-center gap-2 rounded-lg px-3 py-2 text-sm text-ink', index === active && 'bg-page')}
            >
              <Avatar name={person.fullName} size="sm" />
              {person.fullName}
            </li>
          ))}
        </ul>
      )}
      <p role="status" className="sr-only">
        {showing && `${matches.length} ${matches.length === 1 ? 'person' : 'people'} found. Choose with the arrow keys and Enter.`}
      </p>
    </div>
  )
}
