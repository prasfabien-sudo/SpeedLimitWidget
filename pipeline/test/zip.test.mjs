import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { ZipWriter } from '../lib/zip.mjs'
import { readZipEntries } from './helpers.mjs'

test('ZipWriter produit une archive relisible', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'slw-zip-'))
    const file = path.join(dir, 'test.zip')
    const writer = new ZipWriter(file)
    writer.addFile('tile_47_977.json', '{"v":1,"roads":[]}')
    writer.addFile('manifest.json', JSON.stringify({ v: 1, generatedAt: '2026-12-20T10:00:00.000Z' }))
    writer.close()

    const entries = readZipEntries(file)
    assert.equal(entries.size, 2)
    assert.equal(entries.get('tile_47_977.json'), '{"v":1,"roads":[]}')
    assert.equal(JSON.parse(entries.get('manifest.json')).v, 1)
    fs.rmSync(dir, { recursive: true, force: true })
})