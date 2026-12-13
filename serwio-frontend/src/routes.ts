export function devicePanelPath(serviceObjectId: string): string {
  return `/service-objects/${encodeURIComponent(serviceObjectId)}/panel`;
}
