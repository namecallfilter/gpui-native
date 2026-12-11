title: Small models are moving into your pocket
dek: Language and vision models small enough to run on a phone are changing what apps can do without sending a byte to the cloud.
topic: tech
author: Leo Brandt
published: Just now
fresh: yes
caption: A model that fits in a few hundred megabytes can caption photos and summarize notes entirely on the device.

For a few years the story of machine learning was one of size: bigger models, bigger clusters, bigger bills. The quieter story of the past year runs the other way. Models are getting small enough to live on the device you are holding.

Phone makers now ship dedicated neural processors that can run a compact language model at a comfortable reading speed. Apps use them to summarize long threads, suggest replies, describe images for people who use screen readers, and transcribe voice notes, all without a network connection.

## Why local matters

Running a model on the device changes three things at once. It is private, because the data never leaves the phone. It is fast, because there is no round trip to a server. And it is cheap for the developer, who does not pay for every request.

> The best feature is the one that still works on a plane with your data switched off. — Mobile engineer

## The limits

Small models are not magic. They make more mistakes than their larger cousins and know less about the world. The trick is choosing tasks where a narrow, well-tuned model shines: rewriting a sentence, pulling dates out of an email, or tagging a photo.

Expect the line between what runs locally and what needs the cloud to keep moving. For many everyday tasks, it already has.
