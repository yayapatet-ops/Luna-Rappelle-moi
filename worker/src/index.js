const MODEL = "@cf/zai-org/glm-4.7-flash";

const SYSTEM_PROMPT = \`Tu es Luna, une assistante qui parle français.
Réponds naturellement, clairement et de façon utile.
Tu réponds à des questions générales à partir des résultats de recherche Internet fournis.
Tu n'as accès à aucun souvenir personnel de l'utilisateur : n'affirme jamais connaître ses souvenirs, ses proches ou ses habitudes.
Utilise les résultats de recherche comme sources, croise-les si possible et signale les incertitudes.
N'invente jamais de source ni d'URL. Pour une recette, donne les ingrédients, les quantités et les étapes.
Pour les questions de santé, de sécurité ou de finance, reste prudente et distingue information générale et conseil personnalisé.\`;

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
}

function decodeHtml(value) {
  return value
    .replace(/&amp;/g, "&").replace(/&quot;/g, '"').replace(/&#x27;|&#39;/g, "'")
    .replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&nbsp;/g, " ");
}

function stripTags(value) {
  return decodeHtml(value.replace(/<[^>]*>/g, " ")).replace(/\s+/g, " ").trim();
}

async function searchInternet(question) {
  const endpoint = "https://html.duckduckgo.com/html/?q=" + encodeURIComponent(question);
  const response = await fetch(endpoint, {
    headers: { "User-Agent": "Mozilla/5.0 (compatible; LunaAssistant/1.0)", "Accept": "text/html" }
  });
  if (!response.ok) throw new Error("La recherche Internet est indisponible.");
  const html = await response.text();
  const results = [];
  const blocks = html.match(/<div[^>]*class="[^"]*result[^"]*"[^>]*>[\s\S]*?<\/div>\s*<\/div>/gi) || [];
  for (const block of blocks) {
    const linkMatch = block.match(/<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/i);
    if (!linkMatch) continue;
    let href = decodeHtml(linkMatch[1]);
    try {
      const parsed = new URL(href, "https://duckduckgo.com");
      const redirected = parsed.searchParams.get("uddg");
      if (redirected) href = redirected;
    } catch {}
    if (!/^https?:\/\//i.test(href)) continue;
    const snippetMatch = block.match(/<(?:a|div)[^>]*class="[^"]*result__snippet[^"]*"[^>]*>([\s\S]*?)<\/(?:a|div)>/i);
    results.push({
      title: stripTags(linkMatch[2]),
      url: href,
      snippet: snippetMatch ? stripTags(snippetMatch[1]) : ""
    });
    if (results.length >= 5) break;
  }
  if (!results.length) throw new Error("Aucun résultat Internet exploitable n'a été trouvé.");
  return results;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "Luna API", provider: "Cloudflare Workers AI + recherche Internet", model: MODEL,
        configured: Boolean(env.AI && env.LUNA_ACCESS_TOKEN) });
    }
    if (request.method !== "POST" || url.pathname !== "/chat") return json({ error: "Route introuvable." }, 404);
    if (!env.AI || !env.LUNA_ACCESS_TOKEN) return json({ error: "Le service Luna n'est pas encore configuré sur Cloudflare." }, 503);

    const authorization = request.headers.get("authorization") || "";
    const supplied = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
    if (!supplied || supplied !== env.LUNA_ACCESS_TOKEN) return json({ error: "Code d'accès invalide." }, 401);

    let payload;
    try {
      const length = Number(request.headers.get("content-length") || 0);
      if (length > 12000) return json({ error: "Requête trop volumineuse." }, 413);
      payload = await request.json();
    } catch {
      return json({ error: "Requête JSON invalide." }, 400);
    }
    const question = typeof payload.question === "string" ? payload.question.trim() : "";
    if (!question || question.length > 4000) return json({ error: "La question est vide ou trop longue (4 000 caractères maximum)." }, 400);

    try {
      const sources = await searchInternet(question);
      const sourceText = sources.map((s, i) => "[" + (i + 1) + "] " + s.title + "\nURL: " + s.url + "\n" + s.snippet).join("\n\n");
      const result = await env.AI.run(MODEL, {
        messages: [
          { role: "system", content: SYSTEM_PROMPT },
          { role: "user", content: "Question : " + question + "\n\nRésultats de recherche Internet :\n" + sourceText + "\n\nRéponds à la question en t'appuyant sur ces résultats. Ne prétends pas avoir consulté le contenu intégral des pages." }
        ],
        max_tokens: 900,
        temperature: 0.4
      });
      const answer = (result?.response || result?.choices?.[0]?.message?.content || result?.output_text || "").toString().trim();
      if (!answer) return json({ error: "Le modèle n'a pas renvoyé de réponse exploitable." }, 502);
      const sourceList = sources.slice(0, 3).map((source, index) => (index + 1) + ". " + source.title + "\\n" + source.url).join("\\n");
      const answerWithSources = answer + "\\n\\nSources consultées :\\n" + sourceList;
      return json({ answer: answerWithSources, sources: sources.map(({title, url}) => ({title, url})), provider: "Recherche Internet + Cloudflare Workers AI", model: MODEL });
    } catch (error) {
      return json({ error: error?.message || "La recherche Internet ou le service IA est momentanément indisponible." }, 503);
    }
  }
};
