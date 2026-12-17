import type { ChatEvent } from '@/types'

export interface SseFrame {
  event: string
  data: string
}

/** Incremental SSE parser for the unified conversation event protocol. */
export class SseParser {
  private buffer = ''

  feed(chunk: string): SseFrame[] {
    this.buffer = (this.buffer + chunk).replace(/\r\n/g, '\n').replace(/\r/g, '\n')
    const frames: SseFrame[] = []
    let index = this.buffer.indexOf('\n\n')
    while (index !== -1) {
      const block = this.buffer.slice(0, index)
      this.buffer = this.buffer.slice(index + 2)
      const frame = parseBlock(block)
      if (frame) {
        frames.push(frame)
      }
      index = this.buffer.indexOf('\n\n')
    }
    return frames
  }

  flush(): SseFrame[] {
    const remainder = this.buffer
    this.buffer = ''
    if (!remainder.trim()) {
      return []
    }
    const frame = parseBlock(remainder)
    return frame ? [frame] : []
  }
}

function parseBlock(block: string): SseFrame | null {
  let event = ''
  const dataLines: string[] = []
  for (const line of block.split('\n')) {
    if (!line || line.startsWith(':')) {
      continue
    }
    const separator = line.indexOf(':')
    const field = separator >= 0 ? line.slice(0, separator) : line
    let value = separator >= 0 ? line.slice(separator + 1) : ''
    if (value.startsWith(' ')) {
      value = value.slice(1)
    }
    if (field === 'event') {
      event = value
    } else if (field === 'data') {
      dataLines.push(value)
    }
  }
  if (!event || dataLines.length === 0) {
    return null
  }
  return { event, data: dataLines.join('\n') }
}

export function parseChatEvent(frame: SseFrame): ChatEvent | null {
  try {
    const parsed = JSON.parse(frame.data) as unknown
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return null
    }
    return { event: frame.event, data: parsed as Record<string, unknown> }
  } catch {
    return null
  }
}