import { exactGrouped, businessTimestamp } from './value-presentation'
export function BusinessValue({value,date=false}:{value:string;date?:boolean}) {
 const text=date?businessTimestamp(value):exactGrouped(value)
 return <span className="exact-value" title={value}>{text}{text!==value&&<span className="sr-only"> (exact source: {value})</span>}</span>
}
