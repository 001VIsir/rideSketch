import { expect, it } from 'vitest'
import { tileUrl } from '../src/utils/tianditu'

it('天地图矢量、影像及注记均使用 WMTS 墨卡托矩阵和独立浏览器密钥', () => {
  for (const layer of ['vec', 'cva', 'img', 'cia'] as const) {
    const url = new URL(tileUrl(layer, 'test&token').replace('{s}', '1'))
    expect(url.host).toBe('t1.tianditu.gov.cn')
    expect(url.protocol).toBe('https:')
    expect(url.pathname).toBe('/' + layer + '_w/wmts')
    expect(Object.fromEntries(url.searchParams)).toMatchObject({
      LAYER:layer, TILEMATRIXSET:'w', TILECOL:'{x}', TILEROW:'{y}', TILEMATRIX:'{z}', tk:'test&token',
    })
  }
})
