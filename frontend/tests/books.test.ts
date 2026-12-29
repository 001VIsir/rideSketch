import { beforeEach, describe, expect, it, vi } from 'vitest'
import { distanceAt, distances, km, minutes, stopIndex } from '../src/utils/format'
import type { Book } from '../src/api/books'

const entries = new Map<string,string>()
vi.stubGlobal('localStorage', {
  getItem: (key: string) => entries.get(key) ?? null,
  setItem: (key: string, value: string) => entries.set(key, value),
  removeItem: (key: string) => entries.delete(key),
})
const { chat, saveBook, listBooks, removeBook } = await import('../src/api/books')
const book = { title:'环线', legs:[{end:5, distanceMeters:1300},{end:9, distanceMeters:560}] } as Book

describe('路书工作台', () => {
  beforeEach(() => entries.clear())

  it('轨迹索引、累计里程与时间显示一致', () => {
    expect(stopIndex(book, 0)).toBe(0)
    expect(stopIndex(book, 2)).toBe(9)
    expect(km(distanceAt(book, 2))).toBe('1.9')
    expect(minutes(20)).toBe(1)
    expect(distances([[120,30],[120,31],[120,32]])).toEqual([0,1,2])
  })

  it('游客保存和删除在本地完成', async () => {
    const saved = await saveBook(book)
    expect(await listBooks()).toEqual([saved])
    await removeBook(saved.id)
    expect(await listBooks()).toEqual([])
  })

  it('分块传输下仍能显示中文和路线事件', async () => {
    const raw = new TextEncoder().encode('data: {"type":"token","content":"西湖"}\r\n\r\n' +
      'data: {"type":"route","content":{"title":"环线"}}\n\ndata: {"type":"done"}\n\n')
    const stream = new ReadableStream({start(controller) {
      for (const b of raw) controller.enqueue(new Uint8Array([b]))
      controller.close()
    }})
    vi.stubGlobal('fetch', async () => new Response(stream, { headers: {'Content-Type':'text/event-stream'} }))
    const received: unknown[] = []
    await chat('test', 'id', 'westlake', new AbortController().signal, event => received.push(event))
    expect(received).toEqual([{type:'token',content:'西湖'}, {type:'route',content:{title:'环线'}}, {type:'done'}])
  })

  it('保留工具调用顺序、来源和错误状态', async () => {
    const events = [
      {type:'tool_start',content:{name:'search_guide',step:1}},
      {type:'tool_end',content:{name:'search_guide',step:1,ok:true,result:'导出',
        sources:[{title:'保存', text:'点击导出 GPX'}]}},
      {type:'tool_end',content:{name:'plan_pattern',step:2,ok:false,result:'无法匹配',sources:[]}},
      {type:'done'},
    ]
    const sse = events.map(e => 'data: ' + JSON.stringify(e) + '\n\n').join('')
    vi.stubGlobal('fetch', async () => new Response(sse, { headers: {'Content-Type':'text/event-stream'} }))
    const received: unknown[] = []
    await chat('test', 'id', 'westlake', new AbortController().signal, event => received.push(event))
    expect(received).toEqual(events)
  })
})
