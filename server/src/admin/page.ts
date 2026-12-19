import { adminStyles } from "./styles";
import { adminMarkup } from "./markup";
import { adminClientCore } from "./clientCore";
import { adminClientUsers } from "./clientUsers";
import { adminClientReview } from "./clientReview";
import { adminClientActions } from "./clientActions";

/** Renders the admin web page. Kept split into small modules for maintainability. */
export function renderAdminPage(apiKey: string): string {
  const firebaseApiKey = JSON.stringify(apiKey ?? "");
  const script = [adminClientCore, adminClientUsers, adminClientReview, adminClientActions]
    .join("\n")
    .replace("__FIREBASE_API_KEY__", firebaseApiKey);

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <meta name="robots" content="noindex,nofollow" />
  <title>RentEasy Admin Review</title>
${adminStyles}
</head>
<body>
${adminMarkup}
${script}
</body>
</html>`;
}
