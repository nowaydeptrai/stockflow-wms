import {expect,it} from 'vitest'
import {assignmentDiff,assignmentReview,permissionGroup} from './presentation'
it('keeps resource groups distinct and retains reserved permission identities',()=>{
 expect(permissionGroup('STOCK_TRANSFER_READ')).toBe('STOCK TRANSFER')
 expect(permissionGroup('STOCK_ADJUSTMENT_READ')).toBe('STOCK ADJUSTMENT')
 expect(permissionGroup('GOODS_RECEIPT_POST')).toBe('GOODS RECEIPT')
})
it('reviews complete assignments without losing hidden IDs or rounding them',()=>{
 const initial=['9007199254740993','2'],selected=['9007199254740993','3']
 expect(assignmentDiff(initial,selected)).toEqual({added:['3'],removed:['2']})
 expect(assignmentReview(initial,selected,[])).toBe('Add: #3. Remove: #2. Retain: 1.')
 expect(assignmentDiff(initial,initial)).toEqual({added:[],removed:[]})
 expect(assignmentReview([],['9007199254740993'],[])).toContain('#9007199254740993')
})
