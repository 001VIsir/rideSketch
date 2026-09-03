import { describe, expect, it } from 'vitest'
import { cityForTour, regionAt, regions } from '../src/utils/regions'

describe('offline map areas', () => {
  it.each(regions)('can reopen a $name route without a map token', region => {
    const slug = region.key === 'westlake' ? 'hangzhou' : region.key
    expect(cityForTour(slug + '-dog')).toEqual(region)
    expect(regionAt(region.center.split(',').map(Number))).toEqual(region)
  })

  it('does not select an unrelated area', () => {
    expect(regionAt([113.3,23.1])).toBeUndefined()
    expect(cityForTour('unknown-dog')).toBeUndefined()
  })
})
