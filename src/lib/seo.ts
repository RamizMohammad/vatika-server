import { SITE } from "./site";

export function pageHead(path: string, title: string, description: string) {
  const full = `${title} · ${SITE.name}`;
  const img = `${SITE.url}/og-eventflow.jpg`;
  return {
    meta: [
      { title: full },
      { name: "description", content: description },
      { property: "og:title", content: full },
      { property: "og:description", content: description },
      { property: "og:type", content: "website" },
      { property: "og:url", content: SITE.url + path },
      { property: "og:image", content: img },
      { name: "twitter:card", content: "summary_large_image" },
      { name: "twitter:image", content: img },
    ],
    links: [{ rel: "canonical", href: SITE.url + path }],
  };
}
