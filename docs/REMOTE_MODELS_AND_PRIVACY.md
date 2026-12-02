# Remote models and the code they may see

Free is not the same as private. Two providers were removed from this device's configuration on
2026-12-02 after their data terms were read; this note records why, so nobody re-adds them by accident
because a model scored well.

## The rule

Before a model provider is given anything from this repository, its privacy terms must answer three
questions:

1. **Is the prompt stored, and for how long?** "Indefinitely" is an answer.
2. **Is it used for training, licensing or a dataset?** A licence sold to AI labs is still a sale.
3. **Is any of it public?** Some services publish prompts and the first actions of every run.

If any answer is missing, unstated or worse than "no", the provider is for text that is already public.
Not for code, not for logs, not for configuration.

## Coarena (`coarena/*`) — removed, terms are explicit

From `coarena.ai/privacy`:

> "A prompt that runs goes word for word to the providers running its agents and into datasets as the
> task. Prompts are stored as typed and not filtered for personal information, so put nothing in one you
> would not want licensed."

> "**Yes, we sell it.** Our contracts call it a licence, but under California law licensing datasets to
> AI labs for money is a sale."

The free public sample tier publishes **task prompts**, blind preference outcomes, the first three
actions of each run, and which agent ran and how it ended. Retention: "most categories are kept
indefinitely (section 4)". There is no opt-out: "There is no 'Do Not Sell or Share My Personal
Information' link or opt-out setting yet; email us, or withdraw (section 9.2)."

So a task sent there is public and licensed, and cannot be taken back. The limit request opened that day
(`lrq_tM4Ruzwu04A9dZ2Re50Fd7Bc`, 60 requests/minute) was withdrawn rather than used.

## CrowLLM (`crowllm/*`) — removed, terms do not exist

`crowllm.com/privacy` and `crowllm.com/terms` both answer **404**. Nothing on the site states what
happens to a prompt, so there is no answer to any of the three questions. It hosted the free models used
for several lanes (`stepfun`, `minimax`, `particle`, `glm`, `ernie`, `artemis`); removing the provider
removed those lanes with it. That is the cost of not knowing.

If a policy appears, the block can be restored from `~/.config/opencode/opencode.json.bak-crowllm` and
this note updated with what it says. It should not be restored before that.

## What was already sent, and cannot be recalled

The CI-cache review that was run on `coarena/deepseek-v4-1-flash-1017` sent the three workflow files
(including their comments about the repository's structure) to Coarena; the two proposal runs
(`glm-4.7-flash:free`, `particle-1-uncensored:free`) sent the same files to CrowLLM. No credentials were
in either, but the content is out of our hands.

## What is still allowed

Providers whose terms were not read are not "probably fine". The lanes left in place after the removal
(`beam`, `mercury`, `hy4`, `muse`, `nemotron`, `nemotron-vl`, `poolside`, `general`) run on providers
whose data handling has not been verified in this note either. The difference is that this note lists
what was checked, and checking the rest is a task, not an assumption.
