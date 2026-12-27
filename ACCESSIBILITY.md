# Accessibility

The measure is WCAG 2.2 at level AA, applied to an app, together with the accessibility guides of Android.

**Nobody has tried the app with TalkBack, Switch Access, Voice Access or a keyboard on a phone yet.** What follows was
checked without a device. Each line says how, and the last section lists what only a person can find out.

- *Test*: an automatic test on a simulated Android (Robolectric). It proves what the app tells the system, and not what a
  screen reader makes of it.
- *Picture*: a recorded picture that somebody looked at, together with the automatic checks of Android's Accessibility Test
  Framework for contrast, names and touch targets.
- *Computed*: worked out from the colours in the code.
- *Read*: found in the code, without a test.

## Seeing

| What | Checked by |
| --- | --- |
| Every control has a name and a role, no two on a screen have the same name | Test, `ScreenReaderWalkTest`, screen by screen, see below |
| Rows of the list say from when to when, although the start stands above them | Test |
| A screen reader goes through the calendar by time and then from left to right, and has actions for the rooms beside it | Test for the order that the app gives |
| Events in the calendar say whether they are over, new, moved, cancelled or next | Test for over and new, the rest read |
| Zoom and Now say which hours are in view afterwards, the filter says how many events are left | Test for the state that changes, not for the speech |
| Titles and descriptions carry their language, durations are spoken in full words | Test |
| An event opens at full height with a screen reader, with a keyboard and from 150 % text | Test |
| Text at 200 % on a small phone | Picture |
| Contrast of text 4.5:1, of marks and outlines 3:1, light and dark | Computed in a test, and pictures |
| Kinds and tracks differ without red or green vision, and have an icon and a name | Computed in a test, for simulated protanopia and deuteranopia |
| No motion if the system has it turned off | Test for changes of screen, the rest read |

Known gap: in the calendar the title of an event does not carry its language, so a German voice reads an English title.
The list has the same events with their language.

## Moving

| What | Checked by |
| --- | --- |
| Touch targets of 48 dp | Test and pictures. Events in the calendar are as large as their time allows: the list, a zoom or the numbers of a hall lead to the same events |
| Every gesture has another way | Read, some of the other ways also by test, see below |
| Undo and skip in “Plan” are below the answers | Test and picture |
| A message with "Undo" stays as long as the system setting "Time to take action" says | Test |
| Keyboard in the calendar: a block with the focus comes into view, Page Up and Page Down scroll, plus and minus zoom, left and right move the strip of the day | Test |
| What stands on a control is part of its name, for Voice Access | Test |

| Gesture | Other way |
| --- | --- |
| Swipe on a row | Star, menu, named actions |
| Long press | Star in the list, buttons in the event, named actions |
| Pinch, double tap | Zoom buttons, plus and minus |
| Drag of the calendar | Strip of the day, Now, Page Up and Page Down, named actions for the rooms |
| Drag of a sheet | Tap on its handle, Back |
| Swipe on a card in “Plan”, also up to skip it | Buttons, named actions |
| Pull to refresh | Refresh in the filter |

## Hearing

| What | Checked by |
| --- | --- |
| Nothing is told by sound alone: every reminder is a notification with a text | Read |
| An event says if its description promises an interpretation into German Sign Language, and the filter finds these events | Test. The schedule has no field for it, so the app reads the text. "Likely" or "pending confirmation" does not count |

Not there yet: a link from an event to the live audio of its interpretation.

## Thinking and reading

| What | Checked by |
| --- | --- |
| No time limit for any input | Read |
| Changes of the plan can be undone | Test |
| Colour never stands alone | Read, and pictures |

## Screens in `ScreenReaderWalkTest`

Now, choice of the room, calendar, calendar with the whole day, list, search, filter, event, My day, own entry, Plan,
settings and licences. A new screen belongs there too. It does not cover the widget, sharing, updates and the import yet.

Two things in Material's own sheet are left out of the check for roles, its handle and the area around it.

## What only a person with a device can check

- TalkBack: the order in the calendar, whether a change of zoom, Now and the filter are spoken once and not too often,
  whether an event can be read to its last link, and whether the rooms beside the view are easy to reach.
- Pronunciation of German and English titles by a real voice.
- Switch Access and an external keyboard: whether the focus is always visible and never lost, above all in the calendar.
- Voice Access: whether the names that it hears are the ones people say.
- High contrast text, bold text, inverted colours, colour correction and magnification.
- The largest text size of the phone, which grows large text less than small text since Android 14.
- One-handed use while walking, tremor, bright light and a dark hall.
- Whether people with a colour vision deficiency can really tell the narrow bars of the calendar apart.
