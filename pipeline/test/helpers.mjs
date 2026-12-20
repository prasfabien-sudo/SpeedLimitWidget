import assert from 'node:assert/strict'
import fs from 'node:fs'
import { inflateRawSync } from 'node:zlib'
import { crc32 } from '../lib/zip.mjs'

/** Relit une archive produite par ZipWriter a partir de ses en-tetes locaux. */
export function readZipEntries(file) {
    const buffer = fs.readFileSync(file)
    const entries = new Map()
    let offset = 0
    while (offset + 30 <= buffer.length && buffer.readUInt32LE(offset) === 0x04034b50) {
        const method = buffer.readUInt16LE(offset + 8)
        const expectedCrc = buffer.readUInt32LE(offset + 14)
        const compressedSize = buffer.readUInt32LE(offset + 18)
        const size = buffer.readUInt32LE(offset + 22)
        const nameLength = buffer.readUInt16LE(offset + 26)
        const extraLength = buffer.readUInt16LE(offset + 28)
        const name = buffer.subarray(offset + 30, offset + 30 + nameLength).toString('utf8')
        const dataStart = offset + 30 + nameLength + extraLength
        const payload = buffer.subarray(dataStart, dataStart + compressedSize)
        const raw = method === 8 ? inflateRawSync(payload) : payload
        assert.equal(raw.length, size, `taille decompressee de ${name}`)
        assert.equal(crc32(raw), expectedCrc, `CRC de ${name}`)
        entries.set(name, raw.toString('utf8'))
        offset = dataStart + compressedSize
    }
    assert.equal(buffer.readUInt32LE(buffer.length - 22), 0x06054b50, 'enregistrement de fin de repertoire central')
    return entries
}