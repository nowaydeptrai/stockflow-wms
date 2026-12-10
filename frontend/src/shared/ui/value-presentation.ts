// Presentation only: never parse identifiers or exact decimal strings as Number.
export function isExactNumeric(value: unknown): value is string {
  return typeof value === 'string' && /^[+-]?\d+(?:\.\d+)?$/.test(value)
}

export function exactGrouped(value: string): string {
 if (!isExactNumeric(value)) return value
 const [whole,fraction] = value.split('.')
 return whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',') + (fraction === undefined ? '' : '.' + fraction)
}
export function businessTimestamp(value: string): string {
 if (!/^\d{4}-\d{2}-\d{2}T/.test(value)) return value
 const date = new Date(value)
 if (!Number.isFinite(date.getTime())) return value
 const fraction = /\.(\d+)/.exec(value)?.[1]
 return new Intl.DateTimeFormat('en-GB', {timeZone:'Asia/Ho_Chi_Minh',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'}).format(date) + (fraction ? '.' + fraction : '') + ' UTC+07'
}
