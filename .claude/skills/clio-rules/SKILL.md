---
name: clio-rules
description: Use when the way of working on Clio should change or improve - the user wants a rule, skill, convention or CLAUDE.md changed, added or removed ("from now on ...", "improve the release skill", "that rule is wrong", "remember this for the future"), or when a session finds that a skill or CLAUDE.md is wrong, outdated or missing something. Defines how project knowledge is kept and changed.
---

# Improving the project rules

The knowledge a new session needs lives in the repository, so every session works the same way:

| File | Holds | Loaded |
|---|---|---|
| `CLAUDE.md` | Identity, hard rules, build, where things are, pitfalls | Always |
| `.claude/rules/*.md` | Conventions for a kind of file (`paths:` frontmatter) | When a matching file is read |
| `.claude/skills/<name>/SKILL.md` | A workflow, explained step by step | When the task matches its description |

Personal memory or chat history is not a place for project rules: the next session does not see it.

## When to change something

- The user states a new rule or changes one ("from now on ...", "we do it like this").
- A session hits a mistake that a rule would have prevented, or a skill says something that is no longer true
  (a renamed workflow, a moved file, a changed process).
- A step had to be worked out again although it will be needed again.

A one-off decision for a single task is not a rule. Ask when it is unclear whether something should be permanent.

## How to change it

1. Find the one right place. A fact about the code base goes to `CLAUDE.md`; a convention for a file type to a rule;
   a procedure to the skill that covers it. Put each fact in one place only and refer to it from elsewhere.
2. Edit the existing text instead of appending. Remove what the change makes obsolete. A rule file never grows a
   history section; history is in git.
3. Write for a capable reader without context:
   - Say what to do and why, in plain sentences. The reason lets a session handle cases the rule does not name.
   - Name exactly which actions need approval instead of general warnings.
   - Calm wording: no capitals for emphasis, no "never ever", no lists of things not to use unless a real mistake
     happened.
   - English, technical, no conversation details or personal context (the repository is public).
4. Keep the sizes: `CLAUDE.md` under 200 lines, a skill under 300 lines, a rule file under 80 lines. When a file
   gets longer, move detail into a skill or cut what code and git already show.
5. A skill's `description` decides when it loads. It says what the skill covers and the words a request would use.
   When you rename or split a skill, update the table in `CLAUDE.md`.
6. Check that every path, command, workflow and file name in the changed text exists.
7. Commit on the work branch with `docs(rules): ...` or `docs(skills): ...` and include it in the PR. A change to the
   rules alone goes through a small PR into `devel` like any other change; merging it needs the user's OK.
8. Tell the user in one or two sentences what changed and where.

## Review from time to time

When asked to check the rules, or after a large change (a new major version, an upstream update, reworked CI):

- Read `CLAUDE.md`, the rules and every skill.
- Check each path, branch name, workflow and command against the repository.
- Remove stale and duplicated content, and anything that describes the past instead of how to work now.
- Report what was changed and what needs a decision from the user.
