import {expect,it} from 'vitest'
import {parse} from 'lossless-json'
import {account,assignments,editableRole,ids,password,permissionAssignable,roleDetails,userDetails,username,userPage} from './contracts'
it('allowlists account and role data and preserves exact identifiers',()=>{
 const value=parse('{"account":{"id":9007199254740993,"username":"00042","status":"ACTIVE","lockedUntil":null,"passwordHash":"never"},"roles":[{"id":6,"code":"VIEWER","name":"Viewer","token":"never"}],"refreshToken":"never"}')
 expect(userDetails(value)).toEqual({account:{id:'9007199254740993',username:'00042',status:'ACTIVE',lockedUntil:null},roles:[{id:'6',code:'VIEWER',name:'Viewer'}]})
 expect(JSON.stringify(userDetails(value))).not.toContain('never')
 expect(()=>account({id:1,username:'x',status:'OTHER',lockedUntil:null})).toThrow()
})
it('preserves assignment evidence and separates role permissions from effective grants',()=>{
 expect(assignments(parse('[{"warehouseId":9007199254740993,"assignedBy":1,"assignedAt":"2026-12-09T00:00:00Z","secret":"never"}]'))).toEqual([{warehouseId:'9007199254740993',assignedBy:'1',assignedAt:'2026-12-09T00:00:00Z'}])
 expect(roleDetails(parse('{"role":{"id":6,"code":"VIEWER","name":"Viewer"},"permissions":[]}'))).toEqual({role:{id:'6',code:'VIEWER',name:'Viewer'},permissions:[]})
 expect(userPage(parse('{"content":[],"totalElements":9007199254740993}')).total).toBe(9007199254740993n)
})
it('validates password UTF-8 limits and preserves canonical usernames',()=>{
 expect(password('A'.repeat(12))).toHaveLength(12);expect(password('漢'.repeat(24))).toHaveLength(24)
 expect(()=>password('漢'.repeat(25))).toThrow();expect(()=>password(' '.repeat(12))).toThrow()
 expect(()=>password('short')).toThrow();expect(username('Case.Sensitive')).toBe('Case.Sensitive');expect(()=>username('')).toThrow()
})
it('uses exact complete replacement sets and rejects duplicates and noncanonical references',()=>{
 expect(ids(['9007199254740993'],200)[0].toString()).toBe('9007199254740993');expect(ids([],200)).toEqual([])
 expect(()=>ids(['1','1'],200)).toThrow();expect(()=>ids(['01'],200)).toThrow();expect(()=>ids(['1'],0)).toThrow()
})
it('protects system, held and reserved authority without fabricating delegation',()=>{
 expect(editableRole('ADMIN',[])).toBe(false);expect(editableRole('VIEWER',['VIEWER'])).toBe(false);expect(editableRole('VIEWER',['ADMIN'])).toBe(true)
 expect(permissionAssignable('WAREHOUSE_ACCESS_GLOBAL',['WAREHOUSE_ACCESS_GLOBAL'])).toBe(false)
 expect(permissionAssignable('STOCK_ADJUSTMENT_COST_WRITE',['STOCK_ADJUSTMENT_COST_WRITE'])).toBe(false)
 expect(permissionAssignable('USER_READ',[])).toBe(false);expect(permissionAssignable('USER_READ',['USER_READ'])).toBe(true)
})
