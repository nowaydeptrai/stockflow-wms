import { LosslessNumber } from 'lossless-json'

export function int64(value: string): LosslessNumber {
  if (!/^-?(?:0|[1-9]\d{0,18})$/.test(value) || BigInt(value) < -(1n << 63n) ||
      BigInt(value) > (1n << 63n) - 1n) {
    throw new RangeError('Expected an exact signed 64-bit integer.')
  }
  return new LosslessNumber(value)
}

export function decimal(value: string): LosslessNumber {
  if (!/^-?(?:0|[1-9]\d*)(?:\.\d+)?$/.test(value)) {
    throw new RangeError('Expected a plain decimal.')
  }
  return new LosslessNumber(value)
}

export function positiveId(value: unknown): string {
  if (!(value instanceof LosslessNumber) || BigInt(int64(value.value).value) <= 0n) {
    throw new TypeError('Invalid identifier in server response.')
  }
  return value.value
}
