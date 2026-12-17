import { describe, expect, it } from 'vitest'
import { SseParser, parseChatEvent } from './sse'

describe('SseParser', () => {
  it('parses events split across arbitrary chunks and ignores heartbeat comments', () => {
    const body =
      ': ping\n\n' +
      'event: meta\ndata: {"messageId":"m1","sessionId":"s1","pluginId":"p","traceId":"t1"}\n\n' +
      'event: progress\ndata: {"steps":[{"key":"a","title":"A","status":"running"}]}\n\n' +
      ': ping\n\n' +
      'event: text\ndata: {"delta":"你好"}\n\n' +
      'event: done\ndata: {"elapsedMs":12}\n\n'
    const parser = new SseParser()
    const frames = []
    for (let index = 0; index < body.length; index += 7) {
      frames.push(...parser.feed(body.slice(index, index + 7)))
    }
    frames.push(...parser.flush())
    const events = frames.map(parseChatEvent).filter((item) => item !== null)
    expect(events.map((item) => item?.event)).toEqual(['meta', 'progress', 'text', 'done'])
    expect(events[2]?.data.delta).toBe('你好')
    expect(events[3]?.data.elapsedMs).toBe(12)
  })

  it('supports CRLF and returns leftover frame on flush', () => {
    const parser = new SseParser()
    expect(parser.feed('event: text\r\ndata: {"delta":"ok"}\r\n\r\n')).toHaveLength(1)
    const tail = parser.feed('event: error\ndata: {"code":"PLUGIN_ERROR","message":"x"}')
    expect(tail).toHaveLength(0)
    const flushed = parser.flush()
    expect(flushed).toHaveLength(1)
    expect(flushed[0].event).toBe('error')
  })

  it('returns null for malformed or non-object data', () => {
    expect(parseChatEvent({ event: 'text', data: '{broken' })).toBeNull()
    expect(parseChatEvent({ event: 'text', data: '[]' })).toBeNull()
    expect(parseChatEvent({ event: 'text', data: '{"delta":"x"}' })).toEqual({
      event: 'text',
      data: { delta: 'x' }
    })
  })
})
