export const dynamic = "force-static";
export const GET = () => new Response("User-agent: *\nDisallow: /account\nDisallow: /cart\nDisallow: /checkout\nDisallow: /seller\nDisallow: /platform\nDisallow: /api\n", { headers: { "Content-Type": "text/plain" } });
