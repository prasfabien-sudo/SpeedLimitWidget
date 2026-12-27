import test from 'node:test'
import assert from 'node:assert/strict'
import { explicitLimit, inferLimit, looksUrban, parseMaxspeed, parseOneway, roadFromTags } from '../lib/speed-limits.mjs'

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
    assert.equal(parseMaxspeed('FR:zone20'), 20)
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

test('explicitLimit essaye les tags de limite dans l ordre', () => {
    assert.equal(explicitLimit({ maxspeed: '70', 'maxspeed:type': 'FR:urban' }), 70)
    assert.equal(explicitLimit({ 'maxspeed:type': 'FR:urban' }), 50)
    assert.equal(explicitLimit({ 'source:maxspeed': 'FR:rural' }), 80)
    assert.equal(explicitLimit({ 'zone:maxspeed': 'FR:30' }), 30)
    assert.equal(explicitLimit({ 'zone:traffic': 'FR:urban' }), 50)
    assert.equal(explicitLimit({ 'maxspeed:type': 'sign' }), null)
    assert.equal(explicitLimit({}), null)
})

test('looksUrban reconnait les indices urbains', () => {
    assert.equal(looksUrban({ lit: 'yes' }), true)
    assert.equal(looksUrban({ sidewalk: 'both' }), true)
    assert.equal(looksUrban({ abutters: 'residential' }), true)
    assert.equal(looksUrban({ 'source:maxspeed': 'FR:urban' }), true)
    assert.equal(looksUrban({ 'source:maxspeed': 'FR:rural' }), false)
    assert.equal(looksUrban({ lit: 'no' }), false)
    assert.equal(looksUrban({}), false)
})

test('inferLimit applique les defauts francais', () => {
    assert.equal(inferLimit('motorway', {}), 130)
    assert.equal(inferLimit('residential', { lit: 'yes' }), 50)
    assert.equal(inferLimit('residential', {}), 80)
    assert.equal(inferLimit('unclassified', { sidewalk: 'yes' }), 50)
    assert.equal(inferLimit('unclassified', {}), 80)
    assert.equal(inferLimit('primary', {}), null)
    assert.equal(inferLimit('service', { lit: 'yes' }), null)
    assert.equal(inferLimit('motorway_link', {}), null)
})

test('roadFromTags applique les regles de selection', () => {
    const points = [[48.8566, 2.3522], [48.8566, 2.3532]]
    assert.equal(roadFromTags({ highway: 'footway', maxspeed: '20' }, points), null)
    assert.equal(roadFromTags({ highway: 'service', lit: 'yes' }, points), null)
    assert.equal(roadFromTags({ highway: 'residential', maxspeed: '50', area: 'yes' }, points), null)
    assert.equal(roadFromTags({ highway: 'residential', maxspeed: '50' }, [points[0]]), null)

    const living = roadFromTags({ highway: 'living_street' }, points)
    assert.equal(living.limit, 20)
    assert.equal(living.oneway, false)
    assert.equal(living.inferred, undefined)

    const primary = roadFromTags({ highway: 'primary', maxspeed: '90', oneway: 'yes' }, points)
    assert.deepEqual(primary, { limit: 90, oneway: true, pts: points })

    const reversed = roadFromTags({ highway: 'primary', maxspeed: '50', oneway: '-1' }, points)
    assert.equal(reversed.oneway, true)
    assert.deepEqual(reversed.pts, [points[1], points[0]])

    const roundabout = roadFromTags({ highway: 'primary', maxspeed: '50', junction: 'roundabout' }, points)
    assert.equal(roundabout.oneway, true)
})

test('roadFromTags lit les tags de limite alternatifs', () => {
    const points = [[48.8566, 2.3522], [48.8566, 2.3532]]
    assert.equal(roadFromTags({ highway: 'residential', 'maxspeed:type': 'FR:urban' }, points).limit, 50)
    assert.equal(roadFromTags({ highway: 'residential', 'source:maxspeed': 'FR:urban' }, points).limit, 50)
    assert.equal(roadFromTags({ highway: 'residential', 'zone:maxspeed': 'FR:30' }, points).limit, 30)
    assert.equal(roadFromTags({ highway: 'residential', 'zone:traffic': 'FR:rural' }, points).limit, 80)
    const inferred = roadFromTags({ highway: 'residential', lit: 'yes' }, points)
    assert.equal(inferred.limit, 50)
    assert.equal(inferred.inferred, true)
})

test('roadFromTags gere les limites par sens', () => {
    const points = [[48.8566, 2.3522], [48.8566, 2.3532]]
    const directional = roadFromTags(
        { highway: 'primary', 'maxspeed:forward': '30', 'maxspeed:backward': '50' },
        points
    )
    assert.equal(directional.limit, 30)
    assert.equal(directional.fwd, 30)
    assert.equal(directional.bwd, 50)

    const reversed = roadFromTags(
        { highway: 'primary', 'maxspeed:forward': '30', 'maxspeed:backward': '50', oneway: '-1' },
        points
    )
    assert.equal(reversed.fwd, 50)
    assert.equal(reversed.bwd, 30)
    assert.deepEqual(reversed.pts, [points[1], points[0]])
})