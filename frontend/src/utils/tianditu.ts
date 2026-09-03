export type TileStyle = 'vec' | 'img'

export function tileUrl(layer: TileStyle | 'cva' | 'cia', token: string) {
  return 'https://t{s}.tianditu.gov.cn/' + layer + '_w/wmts?SERVICE=WMTS&REQUEST=GetTile' +
    '&VERSION=1.0.0&LAYER=' + layer + '&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles' +
    '&TILECOL={x}&TILEROW={y}&TILEMATRIX={z}&tk=' + encodeURIComponent(token.trim())
}

export function inWestLake([lng, lat]: number[]) {
  return lng >= 120.08 && lng <= 120.21 && lat >= 30.19 && lat <= 30.305
}
