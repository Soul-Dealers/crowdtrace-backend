/** Exact matches only: an SVG or HTML file must never be rendered in the page. */
const KINDS: Record<string, 'image' | 'pdf'> = {
  'image/jpeg': 'image',
  'image/png': 'image',
  'application/pdf': 'pdf',
};

export function previewKind(contentType: string | undefined): 'image' | 'pdf' | undefined {
  return contentType ? KINDS[contentType] : undefined;
}

/** "Photo" or "PDF" for an uploaded file, for places that name evidence without opening it. */
export function fileLabel(contentType: string): string {
  return previewKind(contentType) === 'image' ? 'Photo' : 'PDF';
}

/** Opens a signed link in a new tab. The tab is opened before the request so the browser doesn't block it. */
export async function openSignedFile(link: () => Promise<string>): Promise<string | null> {
  const tab = window.open('', '_blank');
  if (tab) tab.opener = null;
  try {
    const url = await link();
    if (tab) tab.location.href = url;
    else window.location.assign(url);
    return null;
  } catch (err) {
    tab?.close();
    return (err as Error).message;
  }
}
