#pragma once

// Lists that a finger scrolls like a phone's (Android's touch screen; the mouse too): they follow the finger pixel
// by pixel, glide on after a flick and keep the choice while they move. A tap (the release, not the press) chooses
// or acts, so a drag that starts on a row only scrolls; a finger doesn't choose by hovering. The keys and the pad
// still scroll their choice into view, and the wheel moves a row a notch. Like skylanders-portal's menu_draw (the
// games' menus), so both feel the same. UI thread.

#include <cstddef>
#include <cstdint>

#include "imgui.h"

namespace coreoflight {

// A list's scroll; belongs to the list. Reset it ({}) to go back to the top.
struct ListScroll {
  float pos = 0.0f;            // pixels the list is scrolled down
  float velocity = 0.0f;       // pixels per second it still glides
  int followed = -1;           // the choice last scrolled into view
};

// This frame's scroll of a list of `total` rows `pitch` pixels apart (a row and its gap) in the area [a, b];
// `chosen` is the chosen row, `on` whether the list takes input now. Returns the first row to draw: row i is at
// a.y + i * pitch - s.pos (clip the drawing to the area).
int ScrollRows(ListScroll& s, int chosen, int total, float pitch, ImVec2 a, ImVec2 b, bool on);

// The same for a list whose rows' places the caller knows: its content is `content` pixels high, and the choice
// to keep in view spans [choice_top, choice_bottom] in it (choice_top < 0: none changed).
void ScrollArea(ListScroll& s, float content, float choice_top, float choice_bottom, ImVec2 a, ImVec2 b, bool on);

// The mouse moved onto [a, b] (inside the list's area [list_a, list_b], when given): what is there becomes the
// choice. Never a finger: touches choose by a tap.
bool MouseHovers(ImVec2 a, ImVec2 b);
bool MouseHovers(ImVec2 a, ImVec2 b, ImVec2 list_a, ImVec2 list_b);

// The mouse (or the finger) is over [a, b] where it shows inside the list's area [list_a, list_b].
bool OverRow(ImVec2 a, ImVec2 b, ImVec2 list_a, ImVec2 list_b);

// A tap: the button let go (a finger lifted) without a drag that scrolled a list, after a press no button took.
bool Tapped();

// For a button that acts when pressed (call it only when the pointer is over that button): the left button went
// down now. Its lift then is no Tapped(), so it doesn't also choose what the button opened or uncovered.
bool Pressed();

// A finger is on the screen and scrolls a list (its taps don't count meanwhile).
bool ListDragging();

// The scroll bar of a list `content` pixels high, scrolled by `s`, at the right edge x of the area [a, b].
void DrawScrollBar(ImDrawList* dl, const ListScroll& s, float content, ImVec2 a, ImVec2 b, float x, float width,
                   ImU32 color);

}  // namespace coreoflight
