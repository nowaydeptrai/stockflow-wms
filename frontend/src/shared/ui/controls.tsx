import { Children, cloneElement, isValidElement, Component, useEffect, useRef, type ComponentProps, type ReactNode, type ReactElement } from 'react'
import { isExactNumeric } from './value-presentation'

function tableCells(nodes: ReactNode): ReactNode {
  return Children.map(nodes, node => {
    if (!isValidElement(node) || typeof node.type !== 'string') return node
    const element = node as ReactElement<ComponentProps<'td'>>
    const props = element.props
    if (node.type === 'td' && isExactNumeric(props.children)) return cloneElement(element, {className: [props.className, 'numeric-cell'].filter(Boolean).join(' ')})
    if (['thead','tbody','tfoot','tr'].includes(node.type)) return cloneElement(element, {}, tableCells(props.children))
    return node
  })
}

export class FeatureBoundary extends Component<{children:ReactNode},{failed:boolean}> {
  state={failed:false}
  static getDerivedStateFromError(){return {failed:true}}
  render(){return this.state.failed?<ErrorState retry={()=>window.location.reload()}>This module could not be loaded. Reload to retry; saved posting identities remain available.</ErrorState>:this.props.children}
}

export function Button(props: ComponentProps<'button'>) { return <button type="button" {...props} /> }
export function Input(props: ComponentProps<'input'>) { return <input {...props} /> }
export function Select(props: ComponentProps<'select'>) { return <select {...props} /> }
export function SearchField({ label, ...props }: ComponentProps<'input'> & { label: string }) {
  return <label>{label}<Input {...props} type="search" /></label>
}
export function Card({ children }: { children: ReactNode }) { return <section className="surface">{children}</section> }
export function PageHeader({ title, children }: { title: string; children?: ReactNode }) {
  useEffect(() => { document.title = title + ' | StockFlow WMS' }, [title])
  return <header className="page-heading"><h1>{title}</h1>{children}</header>
}
export function Status({ children }: { children: ReactNode }) { return <span className="status-label" data-status={typeof children === 'string' ? children.toUpperCase() : undefined}>{children}</span> }
export function Table(props: ComponentProps<'table'>) {
  return <div className="table-scroll" tabIndex={0} role="region" aria-label={props['aria-label'] ? `${props['aria-label']} - scroll horizontally for more columns` : 'Data table - scroll horizontally for more columns'}><table {...props}>{tableCells(props.children)}</table></div>
}
export function Pagination({ page, hasNext, change }: { page: number; hasNext: boolean; change: (page: number) => void }) {
  return <nav aria-label="Pagination" className="pagination">
    <Button disabled={page === 0} onClick={() => change(page - 1)}>Previous</Button>
    <span aria-live="polite">Page {page + 1}</span>
    <Button disabled={!hasNext} onClick={() => change(page + 1)}>Next</Button>
  </nav>
}
export function Notification({ children, error = false }: { children: ReactNode; error?: boolean }) {
  return <p className="notice" role={error ? 'alert' : 'status'}>{children}</p>
}
export function Loading({ children = 'Loading…' }: { children?: ReactNode }) { return <p role="status">{children}</p> }
export function EmptyState({ children }: { children: ReactNode }) { return <Card><p>{children}</p></Card> }
export function ErrorState({ children, retry }: { children: ReactNode; retry?: () => void }) {
  return <Card><Notification error>{children}</Notification>{retry && <Button onClick={retry}>Retry</Button>}</Card>
}
export function Unauthorized() {
  return <><PageHeader title="Access denied" /><ErrorState>Your current permissions do not allow this page.</ErrorState></>
}
export function Disclosure({ label, children }: { label: string; children: ReactNode }) {
  const details = useRef<HTMLDetailsElement>(null)
  return <details ref={details} className="disclosure" onBlur={event => {
    if (!event.currentTarget.contains(event.relatedTarget)) event.currentTarget.open = false
  }} onKeyDown={event => {
    if (event.key === 'Escape' && details.current?.open) {
      details.current.open = false
      details.current.querySelector('summary')?.focus()
    }
  }}>
    <summary>{label}</summary><div className="disclosure-panel" onClick={event => {
      if (event.target instanceof Element && event.target.closest('a,button') && details.current) details.current.open = false
    }}>{children}</div>
  </details>
}
export function Dialog({ title, children, close }: { title: string; children: ReactNode; close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const element = dialog.current
    const trigger = document.activeElement
    element?.showModal()
    return () => { element?.close(); if (trigger instanceof HTMLElement) trigger.focus() }
  }, [])
  return <dialog ref={dialog} aria-label={title} onCancel={event => { event.preventDefault(); close() }}>
    <h2>{title}</h2>{children}
  </dialog>
}
export function ConfirmationDialog({ title, children, confirm, close }: {
  title: string; children: ReactNode; confirm: () => void; close: () => void
}) {
  return <Dialog title={title} close={close}>{children}<div className="pagination">
    <Button autoFocus className="secondary" onClick={close}>Cancel</Button>
    <Button onClick={confirm}>Confirm</Button>
  </div></Dialog>
}
