import {defineConfig} from '@playwright/test'
const origin=process.env.STOCKFLOW_HTTPS_ORIGIN
if(!origin||!/^https:\/\/localhost:[0-9]+$/.test(origin))throw new Error('An isolated trusted HTTPS origin is required')
export default defineConfig({
 testDir:'./https-tests',workers:1,timeout:60000,
 outputDir:'../backend/logs/phase134/browser-output',
 reporter:[['list'],['json',{outputFile:'../backend/logs/phase134/browser.json'}]],
 use:{baseURL:origin,channel:'msedge',ignoreHTTPSErrors:false,trace:'off',screenshot:'off',video:'off'},
})
