# Set up the Nova Flow AI backend (about 10 minutes, on a computer or phone browser)

Your Backend URL is created by Cloudflare when you deploy. It does not exist before that.

## 1. Gemini key
1. Open https://aistudio.google.com/apikey and sign in with Google.
2. **Create API key**, then copy it. Do not put it in the app, GitHub or a chat.

## 2. Create the Worker
1. Sign up or log in at https://dash.cloudflare.com
2. **Workers & Pages > Create** (application) > **Start with Hello World**.
3. Name it `nova-backend` and press **Deploy**.
4. **Edit code**. Delete everything, paste all of `backend/worker.js`, press **Deploy**.

## 3. Add the two secrets
Worker > **Settings > Variables and Secrets > Add**. Choose type **Secret** for both.

| Name (exactly) | Value |
|---|---|
| `GEMINI_API_KEY` | the key from step 1 |
| `APP_TOKEN` | the password from the APP_TOKEN.txt file you were given (or your own, 30+ random characters) |

Press **Deploy**.

## 4. Check it
Copy the Worker address shown by Cloudflare. It looks like `https://nova-backend.YOURNAME.workers.dev`.
Open it in your browser. You should see:

    {"service":"nova-backend","geminiKeySet":true,"appTokenSet":true}

`false` means that secret is missing or misspelled.

## 5. Connect the app
1. Nova Flow > **AI Settings**.
2. **Backend URL**: the address from step 4.
3. **App password (APP_TOKEN)**: the same value as in step 3.
4. **Save**, then **Test connection**. You should see "Works:" and a reply.
5. In AI Chat ask `آپ کیا کر سکتی ہیں؟` and then `What is the capital of Japan?`

## If the test fails
| Message | Fix |
|---|---|
| Wrong app password | The app and Cloudflare values differ. Paste both again, without spaces |
| Server secrets are not set | Step 3, then Deploy |
| ...model ... not found | Add a variable `GEMINI_MODEL` with a Flash model name listed in AI Studio |
| ...quota... / 429 | Gemini limit reached. Wait, or check your limits in AI Studio |
| Backend address not found | Check the URL and your internet |

Keep APP_TOKEN private: anyone with it and your URL can use your Gemini quota. To change it, edit the
secret in Cloudflare and save the new value in the app.
