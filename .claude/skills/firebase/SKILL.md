---
name: firebase
description: Chef's guidelines for Firebase - region (Sweden/EU), simplicity over enterprise-grade setups, running-cost ceiling. Use when creating or changing Firebase resources or services.
---

Firebase

For general documentation, refer to https://firebase.google.com/docs.

Rules / Guidelines

- We always try to create resources and cloud services as close to our customer base (Sweden), however to a reasonable pricing (EU centric).
- Try to KISS, don't create overly complex solutions to achieve enterprise-grade levels of security, scalability and so on. At the same time don't compromise all these areas for speed of development either. If not sure please ask for guidance when needed.
- Keep running costs within 50-100 SEK per month (see the business-goals skill). If there are significant cost increases then please consult before taking actions.