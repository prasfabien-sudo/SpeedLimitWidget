import fs from 'node:fs'
import { deflateRawSync } from 'node:zlib'

const CRC_TABLE = (() => {
    const table = new Uint32Array(256)
    for (let n = 0; n < 256; n++) {
        let c = n
        for (let k = 0; k < 8; k++) c = (c & 1) !== 0 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
        table[n] = c >>> 0
    }
    return table
})()

/** Calcule le CRC-32 d un tampon (algorithme ZIP). */
export function crc32(data) {
    let crc = 0xffffffff
    for (let i = 0; i < data.length; i++) crc = CRC_TABLE[(crc ^ data[i]) & 0xff] ^ (crc >>> 8)
    return (crc ^ 0xffffffff) >>> 0
}

/**
 * Ecriture d une archive ZIP sans dependance externe.
 * Les entrees sont ecrites au fil de l eau : la memoire ne contient qu un fichier a la fois.
 */
export class ZipWriter {
    constructor(filePath) {
        this.fd = fs.openSync(filePath, 'w')
        this.entries = []
        this.offset = 0
    }

    /** Ajoute un fichier (nom relatif, sans repertoire). */
    addFile(name, data) {
        const nameBytes = Buffer.from(name, 'utf8')
        const raw = Buffer.isBuffer(data) ? data : Buffer.from(data, 'utf8')
        const compressed = deflateRawSync(raw, { level: 9 })
        const useDeflate = compressed.length < raw.length
        const payload = useDeflate ? compressed : raw
        const method = useDeflate ? 8 : 0
        const crc = crc32(raw)

        const header = Buffer.alloc(30)
        header.writeUInt32LE(0x04034b50, 0)
        header.writeUInt16LE(20, 4)
        header.writeUInt16LE(0x0800, 6)
        header.writeUInt16LE(method, 8)
        header.writeUInt16LE(0, 10)
        header.writeUInt16LE(0x21, 12)
        header.writeUInt32LE(crc, 14)
        header.writeUInt32LE(payload.length, 18)
        header.writeUInt32LE(raw.length, 22)
        header.writeUInt16LE(nameBytes.length, 26)
        header.writeUInt16LE(0, 28)

        fs.writeSync(this.fd, header)
        fs.writeSync(this.fd, nameBytes)
        fs.writeSync(this.fd, payload)

        this.entries.push({
            nameBytes,
            method,
            crc,
            compressedSize: payload.length,
            size: raw.length,
            offset: this.offset
        })
        this.offset += header.length + nameBytes.length + payload.length
    }

    /** Ecrit le repertoire central puis ferme l archive. */
    close() {
        const centralStart = this.offset
        let centralSize = 0
        for (const entry of this.entries) {
            const record = Buffer.alloc(46)
            record.writeUInt32LE(0x02014b50, 0)
            record.writeUInt16LE(20, 4)
            record.writeUInt16LE(20, 6)
            record.writeUInt16LE(0x0800, 8)
            record.writeUInt16LE(entry.method, 10)
            record.writeUInt16LE(0, 12)
            record.writeUInt16LE(0x21, 14)
            record.writeUInt32LE(entry.crc, 16)
            record.writeUInt32LE(entry.compressedSize, 20)
            record.writeUInt32LE(entry.size, 24)
            record.writeUInt16LE(entry.nameBytes.length, 28)
            record.writeUInt16LE(0, 30)
            record.writeUInt16LE(0, 32)
            record.writeUInt16LE(0, 34)
            record.writeUInt16LE(0, 36)
            record.writeUInt32LE(0, 38)
            record.writeUInt32LE(entry.offset, 42)
            fs.writeSync(this.fd, record)
            fs.writeSync(this.fd, entry.nameBytes)
            centralSize += record.length + entry.nameBytes.length
        }
        const end = Buffer.alloc(22)
        end.writeUInt32LE(0x06054b50, 0)
        end.writeUInt16LE(0, 4)
        end.writeUInt16LE(0, 6)
        end.writeUInt16LE(this.entries.length, 8)
        end.writeUInt16LE(this.entries.length, 10)
        end.writeUInt32LE(centralSize, 12)
        end.writeUInt32LE(centralStart, 16)
        end.writeUInt16LE(0, 20)
        fs.writeSync(this.fd, end)
        fs.closeSync(this.fd)
        this.fd = null
    }

    /** Ferme le descripteur sans finaliser l archive (en cas d echec). */
    abort() {
        if (this.fd !== null) {
            fs.closeSync(this.fd)
            this.fd = null
        }
    }
}