Check whether newer AI models are available for Chef's AI features and recommend updates.

The app calls no AI model directly: it sends an `AiPurpose` to chef-backend (separate repo), which picks the model per purpose. Model IDs therefore live in chef-backend, not in this repository.

1. List the AI purposes the app uses (`AiPurpose`, `RecipeImageService`, `CookingResourcesService`) so the review covers each one.
2. Check the current model catalogs of the providers chef-backend uses for newer models that fit those purposes.
3. Report recommendations for the user to review: per purpose, the candidate model and a brief performance-vs-cost comparison.
4. Model changes are made in the chef-backend repository, on the user's instruction.