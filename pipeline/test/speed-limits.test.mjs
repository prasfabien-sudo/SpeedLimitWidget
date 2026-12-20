import test from 'node:test'
import assert from 'node:assert/strict'
import { parseMaxspeed, parseOneway, roadFromTags } from '../lib/speed-limits.mjs'

test('parseMaxspeed lit les valeurs usuelles', () => {
    assert.equal(parseMaxspeed('50'), 50)
    assert.equal(parseMaxspeed(' 30 '), 30)
    assert.equal(parseMaxspeed('70 km/h'), 70)
    assert.equal(parseMaxspeed('90 kmh'), 90)
    assert.equal(parseMaxspeed('50 km/h'), 50)
    assert.equal(parseMaxspeed('30 mph'), 48)
    assert.equal(parseMaxspeed('FR:urban'), 50)
    assert.equal(parseMaxspeed('FR:rural'), 80)
    assert.equal(parseMaxspeed('FR:motorway'), 130)
    assert.equal(parseMaxspeed('FR:zone30'), 30)
    assert.equal(parseMaxspeed('zone30'), 30)
    assert.equal(parseMaxspeed('FR:30'), 30)
    assert.equal(parseMaxspeed('walk'), 20)
})

test('parseMaxspeed ignore les valeurs absentes ou non exploitables', () => {
    assert.equal(parseMaxspeed(undefined), null)
    assert.equal(parseMaxspeed(null), null)
    assert.equal(parseMaxspeed(''), null)
    assert.equal(parseMaxspeed('none'), null)
    assert.equal(parseMaxspeed('signals'), null)
    assert.equal(parseMaxspeed('variable'), null)
    assert.equal(parseMaxspeed('50; 30'), null)
    assert.equal(parseMaxspeed('30 mph @ (22:00-06:00)'), null)
    assert.equal(parseMaxspeed('0'), null)
})

test('parseOneway reconnait le sens inverse', () => {
    assert.deepEqual(parseOneway('yes'), { oneway: true, reverse: false })
    assert.deepEqual(parseOneway('1'), { oneway: true, reverse: false })
    assert.deepEqual(parseOneway('-1'), { oneway: true, reverse: true })
    assert.deepEqual(parseOneway('no'), { oneway: false, reverse: false })
    assert.deepEqual(parseOneway(undefined), { oneway: false, reverse: false })
})

test('roadFromTags applique les regles de selection', () => {
    const points = [[48.8566, 2.3522], [48.8566, 2.3532]]
    assert.equal(roadFromTags({ highway: 'footway', maxspeed: '20' }, points), null)
    assert.equal(roadFromTags({ highway: 'residential' }, points), null)
    assert.equal(roadFromTags({ highway: 'residential', maxspeed: '50', area: 'yes' }, points), null)
    assert.equal(roadFromTags({ highway: 'residential', maxspeed: '50' }, [points[0]]), null)

    const living = roadFromTags({ highway: 'living_street' }, points)
    assert.equal(living.limit, 20)
    assert.equal(living.oneway, false)

    const primary = roadFromTags({ highway: 'primary', maxspeed: '90', oneway: 'yes' }, points)
    assert.deepEqual(primary, { limit: 90, oneway: true, pts: points })

    const reversed = roadFromTags({ highway: 'primary', maxspeed: '50', oneway: '-1' }, points)
    assert.equal(reversed.oneway, true)
    assert.deepEqual(reversed.pts, [points[1], points[0]])

    const roundabout = roadFromTags({ highway: 'primary', maxspeed: '50', junction: 'roundabout' }, points)
    assert.equal(roundabout.oneway, true)
})