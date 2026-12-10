import {defineConfig} from 'vite'
// Static browser fixtures on loopback only; production HTTPS is tested by Compose.
export default defineConfig({preview:{host:'localhost',port:5189,strictPort:true}})
