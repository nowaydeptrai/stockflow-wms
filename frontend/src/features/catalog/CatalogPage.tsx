import { EntityReference } from './EntityReference'
import { BusinessValue } from '../../shared/ui/BusinessValue'
import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { Button, Card, ConfirmationDialog, EmptyState, Input, Notification, PageHeader, Pagination, Select, Status, Table } from '../../shared/ui/controls'
import { useAuth } from '../auth/auth-context'
import { int64 } from '../../shared/api/numbers'
import { CatalogForm, ReferencePicker } from './CatalogForm'
import { decodeRow, definitions, display, exactDecimal, pageData, query, type Path, type Resource, type Row } from './contracts'
import { catalogMessage, useCatalogRead } from './read'
import { ReadFeedback } from './ReadFeedback'

const links = {
  warehouses: '/workspace/warehouses', locations: '/workspace/locations', products: '/workspace/products', categories: '/workspace/categories', units: '/workspace/units',
  suppliers: '/workspace/suppliers', customers: '/workspace/customers', barcodes: '/workspace/barcodes',
  'unit-conversions': '/workspace/units?view=conversions',
}

function linkTo(resource: Resource, id: string, product = '') {
  return links[resource] + (resource === 'unit-conversions' ? '&' : '?') +
    new URLSearchParams({ id, ...(product ? { product } : {}) })
}

function safeId(value: string | null) {
  if (!value || !/^[1-9]\d*$/.test(value)) return ''
  try { return int64(value).value } catch { return '' }
}

function useGrants() {
  const { state } = useAuth()
  return state.status === 'authenticated' ? state.user.permissions : []
}

function rowName(row: Row) {
  return String(row.name ?? row.barcode ?? (row.fromUnitId && row.toUnitId ? `${row.fromUnitId} → ${row.toUnitId}` : row.id))
}

function canModify(resource: Resource, row: Row | null, grants: string[], fixedProduct: string) {
  return grants.includes(row ? definitions[resource].write : definitions[resource].create) &&
    (resource !== 'unit-conversions' || !(row?.productId || fixedProduct) || grants.includes('PRODUCT_UPDATE'))
}

function canChangeStatus(resource: Resource, row: Row, grants: string[], fixedProduct: string) {
  if (resource === 'products' && row.status === 'ACTIVE') return grants.includes('PRODUCT_DELETE')
  return canModify(resource, row, grants, fixedProduct)
}

function LedgerLabel({ row }: { row: Row }) {
  return <code className="catalog-label">{String(row.sku ?? row.barcode ?? row.code ?? row.id)}</code>
}

function StatusAction({ resource, row, path, saved }: { resource: Resource; row: Row; path: Path; saved: () => void }) {
  const { session } = useAuth()
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const next = row.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
  const verb = next === 'ACTIVE' ? 'Activate' : resource === 'barcodes' || resource === 'unit-conversions' ? 'Retire' : 'Deactivate'
  async function confirm() {
    if (busy) return
    setOpen(false)
    setBusy(true)
    setError('')
    try {
      await session.api({ path: `${path}/status`, method: 'PATCH',
        body: { status: next, version: int64(String(row.version)) }, decode: () => null })
      saved()
    } catch (failure) { setError(catalogMessage(failure, true)) }
    finally { setBusy(false) }
  }
  return <>
    <Button className="secondary" disabled={busy || Boolean(error)} onClick={() => setOpen(true)}>{busy ? 'Updating…' : verb}</Button>
    {open && <ConfirmationDialog title={verb + ' record'} confirm={() => void confirm()} close={() => setOpen(false)}>
      <p>{verb} {rowName(row)}? Existing references remain linked.</p>
    </ConfirmationDialog>}
    {error && <><Notification error>{error}</Notification>
      <Button className="secondary" onClick={saved}>Reload current record</Button></>}
  </>
}

function Detail({ resource, base, id, fixedProduct, revision, changed }: {
  resource: Resource; base: Path; id: string; fixedProduct: string; revision: number; changed: () => void
}) {
  const grants = useGrants()
  const path = `${base}/${id}` as const
  const result = useCatalogRead(path, revision, data => decodeRow(data, resource, grants))
  const [edit, setEdit] = useState(false)
  const row = result.data
  if (!row) return <ReadFeedback error={result.error} retry={result.refresh} />
  const fields = definitions[resource].fields.filter(field => !field.read || grants.includes(field.read))
  return <Card>
    <PageHeader title={rowName(row)}><Status>{display(row.status)}</Status></PageHeader>
    <dl className="catalog-detail">{fields.map(field => <div key={field.key}><dt>{field.label}</dt>
      <dd>{field.key === 'sku' || field.key === 'code' ? <LedgerLabel row={row} /> :
        field.reference && row[field.key] && grants.includes(definitions[field.reference].read) ?
          <Link to={linkTo(field.reference, String(row[field.key]))}><EntityReference resource={field.reference} id={String(row[field.key])}/></Link> :
          field.type === 'decimal' && typeof row[field.key] === 'string' ? <BusinessValue value={String(row[field.key])}/> : display(row[field.key])}</dd></div>)}
      <div><dt>Version</dt><dd>{display(row.version)}</dd></div>
    </dl>
    <div className="catalog-actions">
      {canModify(resource, row, grants, fixedProduct) && <Button onClick={() => setEdit(true)}>Edit record</Button>}
      {canChangeStatus(resource, row, grants, fixedProduct) &&
        <StatusAction key={String(row.version)} resource={resource} row={row} path={path} saved={changed} />}
      {resource === 'products' && <>
        <Link to={links.barcodes + '?product=' + id}>Manage barcodes</Link>
        {grants.includes('UNIT_READ') && <Link to={links['unit-conversions'] + '&product=' + id}>Product conversions</Link>}
      </>}
    </div>
    {edit && canModify(resource, row, grants, fixedProduct) &&
      <CatalogForm resource={resource} path={path} row={row} close={() => setEdit(false)}
        saved={() => { setEdit(false); changed() }} reload={() => { setEdit(false); changed() }} />}
  </Card>
}

function CatalogList({ base, resource, product, revision, changed, ownerStatus }: {
  base: Path; resource: Resource; product: string; revision: number; changed: () => void; ownerStatus?: string
}) {
  const grants = useGrants()
  const barcode = resource === 'barcodes'
  const conversion = resource === 'unit-conversions'
  const [filters, setFilters] = useState<Record<string, string>>({})
  const [page, setPage] = useState(0)
  const [filterReset, resetFilters] = useState(0)
  const [form, setForm] = useState<Row | 'create' | null>(null)
  const [notice, setNotice] = useState('')
  const filtersForRequest = { ...filters, ...(product && conversion ? { scope: 'PRODUCT', productId: product } : {}) }
  const result = useCatalogRead(query(base, { ...filtersForRequest, page, size: 20 }), revision,
    data => pageData(data, resource, grants))
  const createAllowed = canModify(resource, null, grants, product) && (!barcode || ownerStatus === 'ACTIVE')
  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const next = Object.fromEntries([...new FormData(event.currentTarget)].map(([key, value]) => [key, String(value)]))
    if (next.parentId) delete next.root
    setFilters(next)
    setPage(0)
  }
  return <>
    <div className="catalog-toolbar">
      {!barcode && <form key={filterReset} className="catalog-filters" onSubmit={apply} onReset={()=>{setFilters({});setPage(0);resetFilters(n=>n+1)}}>
        {!conversion && <label>Search<Input type="search" name="search" maxLength={80} /></label>}
        <label>Status<Select name="status"><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option><option value="ALL">All statuses</option></Select></label>
        <details className="advanced-filters"><summary>More filters and sorting</summary><div className="catalog-filters"><label>Sort<Select name="sort"><option value="id,asc">Oldest first</option><option value="id,desc">Newest first</option>
          {!conversion && <><option value={resource === 'products' ? 'sku,asc' : 'code,asc'}>Code ascending</option>
            <option value="name,asc">Name ascending</option><option value="name,desc">Name descending</option></>}
          {conversion && <><option value="fromUnitId,asc">From unit</option><option value="toUnitId,asc">To unit</option></>}
        </Select></label>
        {resource === 'categories' && <label>Hierarchy<Select name="root"><option value="">All levels</option>
          <option value="true">Root categories</option><option value="false">Child categories</option></Select></label>}
        {resource === 'categories' && <ReferencePicker name="parentId" label="Direct parent" resource="categories" optional/>}
        {resource === 'products' && <>
          <ReferencePicker name="categoryId" label="Category" resource="categories" optional/>
          <ReferencePicker name="baseUnitId" label="Base unit" resource="units" optional/>
          <Flag name="trackBatch">Batch tracking</Flag><Flag name="trackExpiry">Expiry tracking</Flag>
        </>}
        {conversion && <>
          {!product && grants.includes('PRODUCT_READ') && <label>Conversion scope<Select name="scope">
            <option value="ALL">All definitions</option><option value="GLOBAL">Global only</option><option value="PRODUCT">Product only</option>
          </Select></label>}
          <ReferencePicker name="fromUnitId" label="From unit" resource="units" optional/>
          <ReferencePicker name="toUnitId" label="To unit" resource="units" optional/>
        </>}
        </div></details><Button type="submit">Apply filters</Button><Button type="reset" className="secondary">Clear filters</Button>
      </form>}
      {createAllowed && <Button onClick={() => setForm('create')}>{barcode ? 'Register barcode' : 'Create ' + (resource === 'categories' ? 'category' : resource === 'unit-conversions' ? 'conversion' : resource.slice(0,-1))}</Button>}
    </div>
    {notice && <Notification>{notice}</Notification>}
    {!result.data ? <ReadFeedback error={result.error} retry={result.refresh} /> : <>
      {result.data.rows.length === 0 ? <EmptyState>No records match this view. Check the status and search filters, or create a record if permitted.</EmptyState> :
        <Table aria-label={definitions[resource].title}>
          <thead><tr><th scope="col">Identifier</th><th scope="col">{conversion ? 'Direction and factor' : barcode ? 'Version' : 'Name'}</th>
            {['products','categories','suppliers','customers'].includes(resource) && <th scope="col">{resource==='products'?'Category / base unit':resource==='categories'?'Parent category':'Contact'}</th>}<th scope="col">Status</th>{barcode && <th scope="col">Actions</th>}</tr></thead>
          <tbody>{result.data.rows.map(row => <tr key={String(row.id)}>
            <td>{barcode ? <LedgerLabel row={row} /> : <Link to={linkTo(resource, String(row.id), product)}><LedgerLabel row={row} /></Link>}</td>
            <td>{conversion ? <><EntityReference resource="units" id={String(row.fromUnitId)}/> to <EntityReference resource="units" id={String(row.toUnitId)}/> / factor <BusinessValue value={String(row.factor)}/><br />
              <small>{row.productId ? <EntityReference resource="products" id={String(row.productId)}/> : 'Global'}</small></> :
              barcode ? display(row.version) : display(row.name)}</td>
            {resource==='products'&&<td>{row.categoryId&&<EntityReference resource="categories" id={String(row.categoryId)}/>}<EntityReference resource="units" id={String(row.baseUnitId)}/></td>}
            {resource==='categories'&&<td>{row.parentId?<EntityReference resource="categories" id={String(row.parentId)}/>:'Root category'}</td>}
            {(resource==='suppliers'||resource==='customers')&&<td>{display(row.email)}<br/>{display(row.phone)}</td>}
            <td><Status>{display(row.status)}</Status></td>
            {barcode && <td><div className="catalog-actions">
              {canModify(resource, row, grants, product) && <Button className="secondary" onClick={() => setForm(row)}>Verify identity</Button>}
              {canChangeStatus(resource, row, grants, product) && (row.status === 'ACTIVE' || ownerStatus === 'ACTIVE') &&
                <StatusAction key={String(row.version)} resource={resource} row={row}
                  path={`${base}/${row.id}`} saved={changed} />}
            </div></td>}
          </tr>)}</tbody>
        </Table>}
      <Pagination page={page} hasNext={BigInt((page + 1) * 20) < result.data.total} change={setPage} />
    </>}
    {form && <CatalogForm resource={resource} row={form === 'create' ? null : form}
      path={form === 'create' ? base : `${base}/${form.id}`} fixedProduct={conversion ? product : undefined}
      close={() => setForm(null)} reload={() => { setForm(null); changed() }} saved={() => { setForm(null); setNotice('Record saved.'); changed() }} />}
  </>
}

function Flag({ name, children }: { name: string; children: ReactNode }) {
  return <label>{children}<Select name={name}><option value="">Either</option>
    <option value="true">Yes</option><option value="false">No</option></Select></label>
}

function IdentifierLookup({ barcode }: { barcode: boolean }) {
  const grants = useGrants()
  const [value, setValue] = useState('')
  const [attempt, retry] = useState(0)
  const [error, setError] = useState('')
  const label = barcode ? 'Exact barcode' : 'SKU'
  const result = useCatalogRead(value ? barcode ? query('/products/barcode', { barcode: value }) :
    `/products/sku/${encodeURIComponent(value)}` : null, attempt,
  data => barcode ? decodeRow(data, 'barcodes', grants, ['sku', 'name', 'productId', 'baseUnitCode']) :
    decodeRow(data, 'products', grants))
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const input = String(new FormData(event.currentTarget).get('lookup') ?? '')
    if (barcode ? (!input.trim() || [...input.trim()].length > 128) :
      !/^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$/.test(input.trim())) {
      setError('Check the identifier format.')
      setValue('')
      return
    }
    setError('')
    setValue(barcode ? input : input.trim())
    retry(n => n + 1)
  }
  return <Card>
    <form className="catalog-filters" onSubmit={submit}><label>{label}<Input name="lookup" required /></label>
      <Button type="submit">Look up</Button></form>
    {error && <Notification error>{error}</Notification>}
    {value && (result.data ? <p><Link to={linkTo('products', String(result.data.productId ?? result.data.id))}>
      {display(result.data.sku)} · {display(result.data.name)}</Link>
      {barcode && <> · <LedgerLabel row={result.data} /> · {display(result.data.baseUnitCode)}</>}</p> :
      <ReadFeedback error={result.error} retry={result.refresh} />)}
  </Card>
}

type Tree = { row: Row; children: Tree[] }
function CategoryTree({ revision }: { revision: number }) {
  const grants = useGrants()
  function decode(value: unknown): Tree[] {
    if (!Array.isArray(value)) throw new TypeError()
    return value.map(node => ({ row: decodeRow(node.category, 'categories', grants), children: decode(node.children) }))
  }
  const result = useCatalogRead('/categories/tree', revision, decode)
  function nodes(tree: Tree[]): ReactNode {
    return <ul>{tree.map(({ row, children }) => <li key={String(row.id)}>
      <Link to={linkTo('categories', String(row.id))}><LedgerLabel row={row} /> {row.name}</Link>
      {children.length > 0 && nodes(children)}
    </li>)}</ul>
  }
  return <Card><h2>Active category tree</h2>
    {!result.data ? <ReadFeedback error={result.error} retry={result.refresh} /> :
      result.data.length ? <div className="category-tree">{nodes(result.data)}</div> : <p>No active categories.</p>}
  </Card>
}

function Preview({ product }: { product: string }) {
  const grants = useGrants()
  const [path, setPath] = useState<Path | null>(null)
  const [revision, refresh] = useState(0)
  const [error, setError] = useState('')
  const result = useCatalogRead(path, revision, data => decodeRow(data, 'unit-conversions', grants,
    ['sourceQuantity', 'targetQuantity', 'direction', 'conversionId', 'conversionVersion', 'definitionProductId']))
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    try {
      const quantity = exactDecimal(String(values.get('quantity')), 14, 6).value
      const from = safeId(String(values.get('fromUnitId')))
      const to = safeId(String(values.get('toUnitId')))
      if (!from || !to) throw new Error('Choose both units.')
      setPath(query('/unit-conversions/quantity', { fromUnitId: from, toUnitId: to, quantity, productId: product }))
      refresh(n => n + 1)
      setError('')
    } catch (failure) {
      setPath(null)
      setError(failure instanceof Error ? failure.message : 'Check preview values.')
    }
  }
  return <Card><h2>Quantity preview</h2><form className="catalog-filters" onSubmit={submit}>
    <ReferencePicker name="fromUnitId" label="From unit" resource="units" />
    <ReferencePicker name="toUnitId" label="To unit" resource="units" />
    <label>Quantity<Input name="quantity" inputMode="decimal" required /></label><Button type="submit">Preview quantity</Button>
  </form>
    {error && <Notification error>{error}</Notification>}
    {path && (result.data ? <p role="status"><strong>{display(result.data.targetQuantity)}</strong> · {display(result.data.direction)} ·
      factor {display(result.data.factor)} · definition {display(result.data.conversionId)} / version {display(result.data.conversionVersion)}</p> :
      <ReadFeedback error={result.error} retry={result.refresh} />)}
  </Card>
}

function ProductContext({ product, children, revision }: { product: string; revision: number; children: (row: Row) => ReactNode }) {
  const grants = useGrants()
  const result = useCatalogRead(product ? `/products/${product}` : null, revision, data => decodeRow(data, 'products', []))
  // The owner context is identification only. Prices are never retained here.
  if (!grants.includes('PRODUCT_READ')) return <EmptyState>Product read access is required.</EmptyState>
  if (!product) return <EmptyState>Select a product to view and register its barcodes.</EmptyState>
  return result.data ? <>{children(result.data)}</> : <ReadFeedback error={result.error} retry={result.refresh} />
}


export function CatalogPage({ module }: { module: Exclude<Resource, 'unit-conversions' | 'warehouses' | 'locations'> }) {
  const grants = useGrants()
  const [params, setParams] = useSearchParams()
  const [revision, refresh] = useState(0)
  const changed = () => refresh(n => n + 1)
  const conversion = module === 'units' && params.get('view') === 'conversions'
  const resource = conversion ? 'unit-conversions' : module
  const rawProduct = resource === 'barcodes' || conversion ? params.get('product') : null
  const product = safeId(rawProduct)
  const rawId = params.get('id')
  const id = safeId(rawId)
  const listPath = links[resource] + (product ? (conversion ? '&' : '?') + 'product=' + product : '')
  const base = `/${resource}` as const
  function setProduct(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const owner = String(new FormData(event.currentTarget).get('owner') ?? '')
    const next = new URLSearchParams()
    if (conversion) next.set('view', 'conversions')
    if (owner) next.set('product', owner)
    setParams(next)
  }
  return <>
    <PageHeader title={definitions[resource].title}><Status>Company-wide</Status></PageHeader>
    {module === 'units' && <nav className="catalog-actions" aria-label="Unit views">
      <Link to={links.units}>Units</Link><Link to={links['unit-conversions']}>Unit conversions</Link>
    </nav>}
    {rawId && !id || rawProduct && !product ? <EmptyState>The record identifier is invalid.</EmptyState> :
      product && !grants.includes('PRODUCT_READ') ? <EmptyState>Product read access is required for this scope.</EmptyState> :
      resource === 'barcodes' ? <>
        <IdentifierLookup barcode />
        <Card><form onSubmit={setProduct} className="catalog-filters">
          <ReferencePicker key={product} name="owner" label="Barcode owner" resource="products" value={product} />
          <Button type="submit">Open product barcodes</Button>
        </form></Card>
        <ProductContext product={product} revision={revision}>{owner => <>
          <h2>{rowName(owner)} · <LedgerLabel row={owner} /></h2>
          <CatalogList key={product} base={`/products/${product}/barcodes`} resource="barcodes"
            product={product} ownerStatus={String(owner.status)} revision={revision} changed={changed} />
        </>}</ProductContext>
      </> : id ? <>
        <p><Link to={listPath}>Back to {definitions[resource].title.toLowerCase()}</Link></p>
        <Detail key={id} resource={resource} base={base} id={id} fixedProduct={product} revision={revision} changed={changed} />
      </> : <>
        {module === 'products' && <details><summary>Exact SKU lookup</summary><IdentifierLookup barcode={false} /></details>}
        {module === 'categories' && <details><summary>Browse category tree</summary>
          <CategoryTree revision={revision} /></details>}
        {conversion && <>
          {grants.includes('PRODUCT_READ') && <Card><form onSubmit={setProduct} className="catalog-filters">
            <ReferencePicker key={product} name="owner" label="Conversion product" resource="products" value={product} optional />
            <Button type="submit">Set product scope</Button>
          </form></Card>}
          <details><summary>Preview an exact quantity conversion</summary><Preview key={product} product={product} /></details>
        </>}
        <CatalogList key={resource + product} base={base} resource={resource} product={product} revision={revision} changed={changed} />
      </>}
  </>
}
