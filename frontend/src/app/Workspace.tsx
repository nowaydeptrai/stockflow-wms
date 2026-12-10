const DashboardPage = lazy(() => import('../features/reporting/DashboardPage').then(module => ({default: module.DashboardPage})))
const AdministrationPage = lazy(() => import('../features/administration/AdministrationPage').then(module => ({default: module.AdministrationPage})))
const ReportsPage = lazy(() => import('../features/reporting/ReportsPage').then(module => ({default: module.ReportsPage})))
const StocktakingPage = lazy(() => import('../features/stocktaking/StocktakingPage').then(module => ({default: module.StocktakingPage})))
const AuditPage = lazy(() => import('../features/stocktaking/AuditPage').then(module => ({default: module.AuditPage})))
const OperationsPage = lazy(() => import('../features/operations/OperationsPage').then(module => ({default: module.OperationsPage})))
const SalesPage = lazy(() => import('../features/sales/SalesPage').then(module => ({default: module.SalesPage})))
const PurchasingPage = lazy(() => import('../features/purchasing/PurchasingPage').then(module => ({default: module.PurchasingPage})))
const InventoryPage = lazy(() => import('../features/inventory/InventoryPage').then(module => ({default: module.InventoryPage})))
const WarehousePage = lazy(() => import('../features/inventory/WarehousePage').then(module => ({default: module.WarehousePage})))
const CatalogPage = lazy(() => import('../features/catalog/CatalogPage').then(module => ({default: module.CatalogPage})))
import {isCatalogModule} from '../features/catalog/contracts'
import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useParams } from 'react-router'
import {useAuth} from '../features/auth/auth-context'
import type { CurrentUser } from '../features/auth/contracts'
import { Button, Card, Disclosure, EmptyState, ErrorState, FeatureBoundary,Loading, PageHeader, Select, Status, Unauthorized } from '../shared/ui/controls'
import { canOpen, modules } from './navigation'
import { WarehouseProvider } from './WarehouseProvider'
import { allWarehouses, useWarehouseScope } from './warehouse-scope'
import { ModuleIcon } from '../shared/ui/ModuleIcon'

const ready: {DashboardPage?: typeof import('../features/reporting/DashboardPage')['DashboardPage'];AdministrationPage?: typeof import('../features/administration/AdministrationPage')['AdministrationPage'];ReportsPage?: typeof import('../features/reporting/ReportsPage')['ReportsPage'];StocktakingPage?: typeof import('../features/stocktaking/StocktakingPage')['StocktakingPage'];AuditPage?: typeof import('../features/stocktaking/AuditPage')['AuditPage'];OperationsPage?: typeof import('../features/operations/OperationsPage')['OperationsPage'];SalesPage?: typeof import('../features/sales/SalesPage')['SalesPage'];PurchasingPage?: typeof import('../features/purchasing/PurchasingPage')['PurchasingPage'];InventoryPage?: typeof import('../features/inventory/InventoryPage')['InventoryPage'];WarehousePage?: typeof import('../features/inventory/WarehousePage')['WarehousePage'];CatalogPage?: typeof import('../features/catalog/CatalogPage')['CatalogPage'];} = {}
// Code is public static content. This warms no identity, reports or other business data.
function preloadModule(id:string){
 const loaders:Record<string,()=>Promise<unknown>>={
  dashboard:()=>import('../features/reporting/DashboardPage').then(module=>{ready.DashboardPage=module.DashboardPage}),reports:()=>import('../features/reporting/ReportsPage').then(module=>{ready.ReportsPage=module.ReportsPage}),
  users:()=>import('../features/administration/AdministrationPage').then(module=>{ready.AdministrationPage=module.AdministrationPage}),roles:()=>import('../features/administration/AdministrationPage').then(module=>{ready.AdministrationPage=module.AdministrationPage}),
  stocktaking:()=>import('../features/stocktaking/StocktakingPage').then(module=>{ready.StocktakingPage=module.StocktakingPage}),audit:()=>import('../features/stocktaking/AuditPage').then(module=>{ready.AuditPage=module.AuditPage}),
  'purchase-orders':()=>import('../features/purchasing/PurchasingPage').then(module=>{ready.PurchasingPage=module.PurchasingPage}),'goods-receipts':()=>import('../features/purchasing/PurchasingPage').then(module=>{ready.PurchasingPage=module.PurchasingPage}),
  'sales-orders':()=>import('../features/sales/SalesPage').then(module=>{ready.SalesPage=module.SalesPage}),'goods-issues':()=>import('../features/sales/SalesPage').then(module=>{ready.SalesPage=module.SalesPage}),
  'stock-transfers':()=>import('../features/operations/OperationsPage').then(module=>{ready.OperationsPage=module.OperationsPage}),'stock-adjustments':()=>import('../features/operations/OperationsPage').then(module=>{ready.OperationsPage=module.OperationsPage}),
  warehouses:()=>import('../features/inventory/WarehousePage').then(module=>{ready.WarehousePage=module.WarehousePage}),locations:()=>import('../features/inventory/WarehousePage').then(module=>{ready.WarehousePage=module.WarehousePage}),
  'inventory-balances':()=>import('../features/inventory/InventoryPage').then(module=>{ready.InventoryPage=module.InventoryPage}),'inventory-movements':()=>import('../features/inventory/InventoryPage').then(module=>{ready.InventoryPage=module.InventoryPage}),batches:()=>import('../features/inventory/InventoryPage').then(module=>{ready.InventoryPage=module.InventoryPage}),
  products:()=>import('../features/catalog/CatalogPage').then(module=>{ready.CatalogPage=module.CatalogPage}),categories:()=>import('../features/catalog/CatalogPage').then(module=>{ready.CatalogPage=module.CatalogPage}),units:()=>import('../features/catalog/CatalogPage').then(module=>{ready.CatalogPage=module.CatalogPage}),barcodes:()=>import('../features/catalog/CatalogPage').then(module=>{ready.CatalogPage=module.CatalogPage}),suppliers:()=>import('../features/catalog/CatalogPage').then(module=>{ready.CatalogPage=module.CatalogPage}),customers:()=>import('../features/catalog/CatalogPage').then(module=>{ready.CatalogPage=module.CatalogPage}),
 }
 if(Object.hasOwn(loaders,id))void loaders[id]().catch(()=>undefined)
}
if(typeof window!=='undefined'&&window.location.pathname.startsWith('/workspace/'))preloadModule(window.location.pathname.split('/')[2])
function ScopeSelect({ allowAll }: { allowAll: boolean }) {
  const scope = useWarehouseScope()
  return <div className="scope-field">
    <label>Warehouse scope<Select value={scope.selection === allWarehouses && !allowAll ? '' : scope.selection}
      disabled={scope.status !== 'ready' || !scope.options.length}
      onChange={event => scope.choose(event.target.value, allowAll)}>
      <option value="">{scope.status === 'loading' ? 'Loading warehouses…' :
        scope.status === 'error' ? 'Warehouse list unavailable' :
        scope.status === 'unavailable' ? 'Warehouse list permission required' :
        scope.options.length ? 'Select a warehouse' : 'No active warehouses'}</option>
      {allowAll && scope.options.length > 0 && <option value={allWarehouses}>All authorized warehouses</option>}
      {scope.options.map(option => <option key={option.id} value={option.id}>{option.code} · {option.name}</option>)}
    </Select></label>
    {scope.status === 'error' && <Button className="secondary" onClick={scope.retry}>Retry warehouse list</Button>}
  </div>
}

export function Workspace() {
  const { state, session } = useAuth()
  const [compact, setCompact] = useState(false)
  const [open, setOpen] = useState(false)
  const location = useLocation()
  const mobileToggle = useRef<HTMLButtonElement>(null)
  const sidebar = useRef<HTMLElement>(null)
  const main=useRef<HTMLElement>(null)
  const body=useRef<HTMLDivElement>(null)
  useEffect(() => {
    const media = window.matchMedia('(max-width:768px)')
    const element = body.current
    const sync = () => { if (element) element.inert = open && media.matches }
    sync(); media.addEventListener('change', sync)
    return () => { media.removeEventListener('change', sync); if (element) element.inert = false }
  }, [open])
  const previousPath=useRef(location.pathname)
  function closeNavigation(restoreFocus = false) {
    if (body.current) body.current.inert = false
    setOpen(false)
    if (restoreFocus) mobileToggle.current?.focus()
  }
  useEffect(()=>{if(previousPath.current!==location.pathname)main.current?.focus({preventScroll:true});previousPath.current=location.pathname},[location.pathname])
  if (state.status !== 'authenticated') return null
  const user = state.user
  const available = modules.filter(entry => canOpen(entry, user.permissions))
  const active = available.find(entry => location.pathname === '/workspace/' + entry.id)
  const groups = [...new Set(available.map(entry => entry.group))]
  const account = location.pathname.startsWith('/account')
  const navLabel = active?.label ?? (account ? 'Account security' : '')
  return <WarehouseProvider key={JSON.stringify(user)} user={user} allowAll={active?.scope === 'all'}>
    <div className={'workspace' + (compact ? ' compact' : '') + (open ? ' nav-open' : '')}>
      <a className="skip-link" href="#main-content">Skip to content</a>
      <aside ref={sidebar} className="workspace-sidebar" id="workspace-navigation" onKeyDown={event => {
        if (event.key === 'Escape' && open) {
          closeNavigation(true)
        }
        if (event.key === 'Tab' && open && window.matchMedia('(max-width:768px)').matches) {
          const items = sidebar.current?.querySelectorAll<HTMLElement>('a,button')
          const first = items?.[0], last = items?.[items.length - 1]
          if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus() }
          else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus() }
        }
      }}>
        <Button className="mobile-nav-close secondary" aria-label="Close navigation" onClick={() => closeNavigation(true)}><ModuleIcon name="close" />Close navigation</Button>
        <Link className="workspace-brand" to="/workspace" onClick={() => closeNavigation(location.pathname === '/workspace')}>
          <img src="/stockflow-mark.svg" alt="" width="32" height="32" /><span>StockFlow WMS</span>
        </Link>
        <nav aria-label="Modules">
          {groups.map(group => <section key={group} aria-label={group}>
            <h2>{group}</h2>
            {available.filter(entry => entry.group === group).map(entry =>
              <NavLink onPointerEnter={()=>preloadModule(entry.id)} onFocus={()=>preloadModule(entry.id)} key={entry.id} to={'/workspace/' + entry.id} onClick={() => closeNavigation(location.pathname === '/workspace/' + entry.id)} title={entry.label}>
                <span className="nav-mark" aria-hidden="true"><ModuleIcon name={entry.id}/></span>
                <span>{entry.label}</span>
              </NavLink>)}
          </section>)}
        </nav>
      </aside>
      {open && <button className="nav-backdrop" aria-label="Close navigation backdrop" tabIndex={-1} onClick={() => closeNavigation(true)} />}
      <div ref={body} className="workspace-body">
        <header className="workspace-top">
          <Button className="sidebar-toggle secondary" aria-label={compact ? 'Expand sidebar' : 'Collapse sidebar'}
            aria-controls="workspace-navigation" aria-expanded={!compact} onClick={() => setCompact(!compact)}><ModuleIcon name="menu" /></Button>
          <Button ref={mobileToggle} className="mobile-toggle secondary" aria-label="Toggle navigation" aria-controls="workspace-navigation"
            aria-expanded={open} onClick={() => {
              setOpen(!open)
              if (!open) requestAnimationFrame(() => sidebar.current?.querySelector('button')?.focus())
            }}><ModuleIcon name="menu" /></Button>
          <ScopeSelect allowAll={active?.scope === 'all'} />
          <Disclosure label={user.username}>
            <Link to="/account">Account security</Link>
            <Button onClick={() => void session.logout().catch(() => undefined)}>Sign out</Button>
          </Disclosure>
        </header>
        <main ref={main} id="main-content" tabIndex={-1} className="workspace-main">
          <nav aria-label="Breadcrumb" className="breadcrumbs">
            <Link to="/workspace">Workspace</Link>{active && <span>{active.group}</span>}
            {navLabel && <span aria-current="page">{navLabel}</span>}
          </nav>
          <FeatureBoundary key={location.pathname}><Suspense fallback={<Loading>Loading module…</Loading>}><Outlet /></Suspense></FeatureBoundary>
        </main>
      </div>
    </div>
  </WarehouseProvider>
}

function canView(entry: typeof modules[number], user: CurrentUser) {
  return canOpen(entry, user.permissions)
}

export function WorkspaceHome() {
  const { state } = useAuth()
  if (state.status !== 'authenticated') return null
  const dashboard = modules.find(entry => entry.id === 'dashboard')
  return <><PageHeader title="Warehouse workspace" /><EmptyState>
    {dashboard && canView(dashboard, state.user) ?
      <>Choose a module to begin, or open the <Link to="/workspace/dashboard">Dashboard</Link>.</> :
      'Choose an available module from the navigation.'}
  </EmptyState><Card><details><summary>Available modules</summary><nav aria-label="Workspace module index"><ul>{modules.filter(entry=>canView(entry,state.user)).map(entry=><li key={entry.id}><Link to={'/workspace/'+entry.id}>{entry.label}</Link></li>)}</ul></nav></details></Card></>
}

export function ModulePage() {
 // Freeze constructors for this mounted route; code warming must never replace an active editor.
 const [selectedPages]=useState(()=>({DashboardPage:ready.DashboardPage??DashboardPage,AdministrationPage:ready.AdministrationPage??AdministrationPage,ReportsPage:ready.ReportsPage??ReportsPage,StocktakingPage:ready.StocktakingPage??StocktakingPage,AuditPage:ready.AuditPage??AuditPage,OperationsPage:ready.OperationsPage??OperationsPage,SalesPage:ready.SalesPage??SalesPage,PurchasingPage:ready.PurchasingPage??PurchasingPage,InventoryPage:ready.InventoryPage??InventoryPage,WarehousePage:ready.WarehousePage??WarehousePage,CatalogPage:ready.CatalogPage??CatalogPage}))
 const ReadyDashboardPage=selectedPages.DashboardPage
 const ReadyAdministrationPage=selectedPages.AdministrationPage
 const ReadyReportsPage=selectedPages.ReportsPage
 const ReadyStocktakingPage=selectedPages.StocktakingPage
 const ReadyAuditPage=selectedPages.AuditPage
 const ReadyOperationsPage=selectedPages.OperationsPage
 const ReadySalesPage=selectedPages.SalesPage
 const ReadyPurchasingPage=selectedPages.PurchasingPage
 const ReadyInventoryPage=selectedPages.InventoryPage
 const ReadyWarehousePage=selectedPages.WarehousePage
 const ReadyCatalogPage=selectedPages.CatalogPage
  const { module } = useParams()
  const { state } = useAuth()
  const scope = useWarehouseScope()
  const entry = modules.find(item => item.id === module)
  if (!entry) return <PageHeader title="Page unavailable" />
  if (state.status !== 'authenticated' || !canView(entry, state.user)) return <Unauthorized />
  if (module && isCatalogModule(module)) return <ReadyCatalogPage key={module} module={module} />
  if (module === 'warehouses' || module === 'locations') return <ReadyWarehousePage key={module} locations={module === 'locations'} />
  if (module === 'inventory-balances' || module === 'inventory-movements' || module === 'batches') return <ReadyInventoryPage key={module} module={module} />
  if (module === 'purchase-orders' || module === 'goods-receipts') return <ReadyPurchasingPage key={module} kind={module} />
  if (module === 'sales-orders' || module === 'goods-issues') return <ReadySalesPage key={module} issue={module === 'goods-issues'} />
  if (module === 'stock-transfers' || module === 'stock-adjustments') return <ReadyOperationsPage key={module} kind={module} />
  if (module === 'stocktaking') return <ReadyStocktakingPage />
  if (module === 'audit') return <ReadyAuditPage />
  if (module === 'dashboard') return <ReadyDashboardPage />
  if (module === 'reports') return <ReadyReportsPage />
  if (module === 'users' || module === 'roles') return <ReadyAdministrationPage roles={module === 'roles'} />
  const usable = scope.selection && (scope.selection !== allWarehouses || entry.scope === 'all')
  return <>
    <PageHeader title={entry.label}><Status>Planned module</Status></PageHeader>
    {entry.scope && scope.status === 'loading' && <Loading>Checking active warehouse access…</Loading>}
    {entry.scope && scope.status === 'error' && <ErrorState retry={scope.retry}>The warehouse list could not be loaded.</ErrorState>}
    {entry.scope && scope.status === 'unavailable' && <EmptyState>Your account cannot list warehouses.</EmptyState>}
    {entry.scope && scope.status === 'ready' && !usable && <EmptyState>
      {scope.options.length ? 'Select an active warehouse to set this module’s scope.' : 'No active warehouses are available to this account.'}
    </EmptyState>}
    <EmptyState>This module’s workflows will be added in a later phase.</EmptyState>
  </>
}
