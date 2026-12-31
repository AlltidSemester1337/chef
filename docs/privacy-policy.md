# Chef — Privacy Policy

**Effective date:** 2026-12-31

Chef ("the app", "we", "us") is a cooking assistant: an Android app and a website. It is operated and maintained by Karl Enberg, a private individual in Sweden, who is the data controller. This policy explains what data Chef collects, why, who processes it, and how you can have it deleted.

Contact: **humlekottekonsult@gmail.com**

## 1. Data we collect

| Data | When | Why |
|------|------|-----|
| **Email address and password** (the password is handled by Firebase Authentication and we never see it) | When you create an account, in the app or on the website | To sign you in and verify your email |
| **Chat messages** you type or speak, and Chef's replies | When you use the chat | To generate recipes and answers, and to keep your chat history between sessions |
| **Display name** (optional) | If you choose one in the account menu | Other signed-in Chef users see it as "Shared by …" on the recipes you share. You can change or remove it at any time, and it is deleted with your account |
| **Recipes, variants and lists** you save | When you save or organise recipes | To show your collection. Saved recipes are part of a shared recipe collection that other Chef users can browse |
| **Detected cooking preferences** (e.g. "vegetarian, likes spicy food") | Derived automatically from your chats | To personalise suggestions |
| **Liked messages** | When you like a reply | To remember replies you liked |
| **Usage counter** of AI interactions | Each AI request | To enforce the beta usage limit |
| **App usage and device data** (app interactions, app-instance ID, device model, OS version) | Automatically, via Firebase Analytics | To understand how the app is used and improve it |
| **Diagnostic traces** of AI requests (type of request, AI model, message count and length, token counts, timing, type of error). They do not contain your messages, Chef's replies or your user ID | Each AI request | To monitor the speed, cost and reliability of the AI features |
| **Server logs** (IP address, time, requested address, app or browser version) | When the app contacts our server, or when you open one of our recipe pages on the web | To keep the service secure and find faults |

**Voice input:** when you use the microphone, your speech is turned into text by your device's built-in Android speech recognition service (for example Google's). Chef receives only the resulting text and never stores audio recordings. The speech service your device provides may process audio under its own privacy policy.

We do **not** collect your location, contacts, photos, or payment information. Chef has no ads.

**Recipe pages on the web:** we show a few recipes, chosen by us, on web pages that anyone can open without an account. Those pages use no cookies.

Other recipes can be read on the web only by signing in with a Chef account, and the same rules apply as in the app: you see your own recipes and the ones shared with all Chef users. When you sign in, we set one cookie that keeps you signed in for up to 24 hours. It is needed for the sign-in to work and is not used for anything else. Signing out removes it. The web pages use no analytics or advertising.

**Accounts on the web:** you can create an account, verify your email address and reset your password on the website. Your email address and password go directly from your browser to Firebase Authentication. It is the same account as in the app.

## 2. Third parties that process your data

We use these service providers to run the app. They process data on our behalf, only for the purposes described here:

- **Google Firebase** (Authentication, Cloud Firestore, Storage, Analytics, App Check): account, stored content, and usage analytics. Firebase Authentication, which handles your email address and password, processes data in the United States. Recipes, chat history and preferences are stored in Cloud Firestore in Stockholm, Sweden (`europe-north2`). Recipe images and videos are stored in Cloud Storage in the same region since 2026-12-28. The older copy in the United States was deleted on 2026-12-30; Google erases it for good on 2027-01-06. The previous Firebase Realtime Database copy was deleted on 2026-10-08 after the move. [Firebase privacy](https://firebase.google.com/support/privacy)
- **Google Cloud Run and Cloud Logging**: running our server (Stockholm, Sweden) and the recipe pages on the web (Finland), and storing their server logs. Google does not guarantee that the logs are stored in the EU.
- **Google Cloud Vertex AI / Imagen**: generating recipe images from recipe descriptions.
- **Google Cloud Text-to-Speech**: reading Chef's replies aloud. The reply text is sent for synthesis.
- **Berget.ai**: the large language model that powers chat, recipe extraction and preference detection. Your chat messages are sent to Berget.ai to generate replies. [Berget.ai privacy](https://berget.ai)
- **Langfuse**: storing diagnostic traces of AI requests in the EU (Ireland). The traces contain technical measurements only, not your messages, Chef's replies or your user ID. The exception is the developer's own test account, where the text is included. [Langfuse privacy](https://langfuse.com/privacy)

We do **not** sell your personal data or share it for advertising.

## 3. Storage, security and retention

All data is sent over encrypted connections (HTTPS/TLS). Account data, chat history, preferences and lists are kept while your account exists. A display name is kept until you remove it or delete your account. Diagnostic traces have no fixed deletion date; they contain no message text and no user ID. Server logs are deleted after 30 days. Analytics data is kept according to Firebase Analytics' default retention settings.

## 4. Deleting your data

You can delete your account at any time in the app, or by emailing us (for example if you only use the website). See **[How to delete your Chef account and data](delete-account.md)** for what is deleted and what is kept.

## 5. AI-generated content

Recipes, tips and chat replies are generated by AI and can contain mistakes, including wrong cooking times, temperatures, or allergen information. Always use your own judgment about food safety.

## 6. Children

Chef is not directed at children under 13, and we do not knowingly collect data from them. If you believe a child has created an account, contact us and we will delete it.

## 7. Your rights

If you live in the EU/EEA, the GDPR gives you the right to access, correct, delete, or export your personal data, and to object to or restrict its processing. Email us to use these rights. You can also complain to your data protection authority (in Sweden, IMY).

## 8. Changes

If this policy changes, we will update the effective date above. If a change is significant, we will tell you in the app.
