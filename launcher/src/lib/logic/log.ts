import type { LogLine } from '../ipc'

export const LOG_LIMIT = 2000
export type LogFilter = 'all' | 'warn' | 'error'

export const appendLog = (lines: LogLine[], next: LogLine[]): LogLine[] => [...lines, ...next].slice(-LOG_LIMIT)

/** "Warnings" includes errors: whoever asks for trouble wants all of it. */
export function filterLog(lines: LogLine[], filter: LogFilter): LogLine[] {
  if (filter === 'all') return lines
  return lines.filter((l) => l.level === 'error' || (filter === 'warn' && l.level === 'warn'))
}
