export const regions = [
  { name: '北京', key: 'beijing', center: '116.424,39.936', bounds: [116.23, 39.85, 116.49, 40.055] },
  { name: '杭州', key: 'westlake', center: '120.143,30.247', bounds: [120.08, 30.19, 120.21, 30.305] },
  { name: '上海', key: 'shanghai', center: '121.47,31.23', bounds: [121.34, 31.14, 121.59, 31.33] },
  { name: '南宁', key: 'nanning', center: '108.34,22.82', bounds: [108.19, 22.71, 108.50, 22.93] },
] as const

export type Region = typeof regions[number]
export function regionAt([x,y]: number[]) {
  return regions.find(({bounds:[w,s,e,n]}) => x>=w && x<=e && y>=s && y<=n)
}

export function cityForTour(tour: unknown) {
  return regions.find(region => tour === (region.key === 'westlake' ? 'hangzhou' : region.key) + '-dog')
}
