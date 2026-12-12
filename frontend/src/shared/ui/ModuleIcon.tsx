const paths: Record<string, string> = {
  dashboard: 'M3 3h7v7H3z M14 3h7v11h-7z M3 14h7v7H3z M14 18h7v3h-7z',
  products: 'M3 7l9-4 9 4v10l-9 4-9-4z M3 7l9 4 9-4 M12 11v10',
  categories: 'M4 3h6v5H4z M14 16h6v5h-6z M4 16h6v5H4z M7 8v4h10v4 M7 12v4',
  units: 'M3 8h18v8H3z M7 8v4 M11 8v6 M15 8v4 M19 8v6',
  barcodes: 'M3 4v16 M6 4v16 M10 4v16 M12 4v16 M17 4v16 M21 4v16',
  suppliers: 'M3 7h11v10H3z M14 11h4l3 4v2h-7 M5 19h3 M16 19h3',
  customers: 'M7 10a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M17 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M2 21v-4a5 5 0 0 1 10 0v4 M14 15h3a5 5 0 0 1 5 5',
  warehouses: 'M2 9l10-6 10 6v12H2z M7 21V11h10v10 M7 15h10',
  locations: 'M12 22S4 14 4 9a8 8 0 0 1 16 0c0 5-8 13-8 13z M9 9h6',
  'inventory-balances': 'M3 4h18v17H3z M3 10h18 M10 4v17 M14 14h4 M14 18h4',
  'inventory-movements': 'M3 7h17 M16 3l4 4-4 4 M21 17H4 M8 13l-4 4 4 4',
  batches: 'M3 5h18v16H3z M3 10h18 M8 5v5 M16 5v5 M7 14h3 M14 17h3',
  'purchase-orders': 'M5 3h14v18H5z M8 7h8 M8 11h8 M8 15h5 M15 18h5',
  'goods-receipts': 'M3 12v9h18v-9 M12 3v13 M7 11l5 5 5-5',
  'sales-orders': 'M5 3h14v18H5z M8 7h8 M8 11h8 M8 16l2 2 5-5',
  'goods-issues': 'M3 12v9h18v-9 M12 16V3 M7 8l5-5 5 5',
  'stock-transfers': 'M2 5h6v6H2z M16 13h6v6h-6z M9 7h10l-3-3 M19 7l-3 3 M15 17H5l3 3 M5 17l3-3',
  'stock-adjustments': 'M3 6h18 M3 18h18 M8 3v6 M16 15v6 M3 12h18 M12 9v6',
  stocktaking: 'M5 4h14v17H5z M9 2h6v4H9z M8 10l2 2 5-5 M8 16h8',
  reports: 'M3 3v18h18 M7 17v-5 M12 17V7 M17 17V4',
  audit: 'M5 3h12v7 M5 3v18h8 M8 7h5 M8 11h3 M19 18l3 4 M19 14a4 4 0 1 0 0 8 4 4 0 0 0 0-8',
  users: 'M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8 M4 22v-3a8 8 0 0 1 16 0v3',
  roles: 'M12 2l9 4v6c0 5-9 10-9 10S3 17 3 12V6z M8 12l3 3 5-6',
  menu: 'M3 5h18 M3 12h18 M3 19h18',
  close: 'M5 5l14 14 M19 5L5 19',
  eye: 'M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12 M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0',
  'eye-off': 'M3 3l18 18 M10.6 5.1A12 12 0 0 1 12 5c6.5 0 10 7 10 7a18 18 0 0 1-3 3.8 M6.2 6.2A18 18 0 0 0 2 12s3.5 7 10 7a12 12 0 0 0 5.8-1.8 M9.9 9.9a3 3 0 0 0 4.2 4.2',
}

export function ModuleIcon({ name }: { name: string }) {
  return <svg className="module-icon" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false"><path d={paths[name] ?? paths.products} /></svg>
}
