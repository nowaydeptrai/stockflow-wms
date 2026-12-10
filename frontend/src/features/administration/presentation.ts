import type {Named} from './contracts'
export function permissionGroup(code:string){
 const resources=['STOCKTAKING','STOCK_TRANSFER','STOCK_ADJUSTMENT','GOODS_RECEIPT','GOODS_ISSUE','PURCHASE_ORDER','SALES_ORDER','WAREHOUSE_ACCESS','INVENTORY','PRODUCT','PURCHASE','SALES','USER']
 return (resources.find(resource=>code===resource||code.startsWith(resource+'_'))??code.split('_')[0]).replaceAll('_',' ')
}
export function assignmentDiff(initial:string[],selected:string[]){return {added:selected.filter(id=>!initial.includes(id)),removed:initial.filter(id=>!selected.includes(id))}}
export function assignmentReview(initial:string[],selected:string[],items:Named[]){const diff=assignmentDiff(initial,selected);const name=(id:string)=>items.find(item=>item.id===id)?.code??'#'+id;return `Add: ${diff.added.map(name).join(', ')||'None'}. Remove: ${diff.removed.map(name).join(', ')||'None'}. Retain: ${selected.filter(id=>initial.includes(id)).length}.`}
