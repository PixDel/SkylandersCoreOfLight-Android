#include "touch_scroll.h"

#include <algorithm>
#include <cmath>

namespace coreoflight {
namespace {

// The finger (or mouse) that holds a list: where it was last frame, whether it scrolled yet. `scrolled` stays until
// the frame after the release, so that release isn't a tap (Tapped).
struct Drag {
  const ListScroll* list = nullptr;
  float start_y = 0.0f, last_y = 0.0f;
  bool scrolled = false;
  int released_frame = -1;
} g_drag;

void Follow(ListScroll& s, float content, ImVec2 a, ImVec2 b, bool on, float pitch, bool* keep_choice) {
  const ImGuiIO& io = ImGui::GetIO();
  const float view = b.y - a.y;
  const float dt = std::max(io.DeltaTime, 1.0f / 240.0f);
  if (on && ImGui::IsMouseClicked(ImGuiMouseButton_Left) && ImGui::IsMouseHoveringRect(a, b, false)) {
    g_drag.list = &s;
    g_drag.start_y = g_drag.last_y = io.MousePos.y;
    g_drag.scrolled = false;
    s.velocity = 0.0f;  // a finger stops a gliding list
  }
  if (g_drag.list == &s) {
    if (!on || !ImGui::IsMouseDown(ImGuiMouseButton_Left)) {
      g_drag.list = nullptr;
      if (g_drag.scrolled) {
        g_drag.released_frame = ImGui::GetFrameCount();
        if (std::fabs(s.velocity) < 60.0f) s.velocity = 0.0f;
      }
    } else {
      // A few pixels of slack, so that a tap that wobbles stays a tap.
      if (!g_drag.scrolled && std::fabs(io.MousePos.y - g_drag.start_y) > std::max(10.0f, pitch * 0.15f)) {
        g_drag.scrolled = true;
        g_drag.last_y = io.MousePos.y;
      }
      if (g_drag.scrolled) {
        const float dy = io.MousePos.y - g_drag.last_y;
        g_drag.last_y = io.MousePos.y;
        s.pos -= dy;
        s.velocity = 0.6f * s.velocity + 0.4f * (-dy / dt);
        *keep_choice = true;
      }
    }
  } else if (s.velocity != 0.0f) {
    s.pos += s.velocity * dt;
    s.velocity *= std::exp(-4.0f * dt);
    if (std::fabs(s.velocity) < 20.0f) s.velocity = 0.0f;
  }
  if (on && io.MouseWheel != 0.0f && ImGui::IsMouseHoveringRect(a, b, false)) {
    s.pos -= io.MouseWheel * pitch;
    s.velocity = 0.0f;
  }
  const float max_pos = std::max(0.0f, content - view);
  if (s.pos < 0.0f || s.pos > max_pos) {
    s.pos = std::clamp(s.pos, 0.0f, max_pos);
    s.velocity = 0.0f;
  }
}

}  // namespace

int ScrollRows(ListScroll& s, int chosen, int total, float pitch, ImVec2 a, ImVec2 b, bool on) {
  bool keep = false;
  Follow(s, float(std::max(total, 0)) * pitch, a, b, on, pitch, &keep);
  if (keep) s.followed = chosen;  // the choice stays; the list doesn't jump back to it
  if (chosen != s.followed) {
    s.followed = chosen;
    const float view = b.y - a.y, top = float(chosen) * pitch;
    if (top < s.pos) s.pos = top;
    if (top + pitch > s.pos + view) s.pos = top + pitch - view;
    s.pos = std::clamp(s.pos, 0.0f, std::max(0.0f, float(total) * pitch - view));
    s.velocity = 0.0f;
  }
  return pitch > 0.0f ? int(s.pos / pitch) : 0;
}

void ScrollArea(ListScroll& s, float content, float choice_top, float choice_bottom, ImVec2 a, ImVec2 b, bool on) {
  bool keep = false;
  Follow(s, content, a, b, on, 50.0f, &keep);
  if (keep || choice_top < 0.0f) return;
  const float view = b.y - a.y;
  if (choice_top < s.pos) s.pos = choice_top;
  if (choice_bottom > s.pos + view) s.pos = choice_bottom - view;
  s.pos = std::clamp(s.pos, 0.0f, std::max(0.0f, content - view));
  s.velocity = 0.0f;
}

bool MouseHovers(ImVec2 a, ImVec2 b) {
  const ImGuiIO& io = ImGui::GetIO();
  return io.MouseSource != ImGuiMouseSource_TouchScreen && ImGui::IsMouseHoveringRect(a, b, false) &&
         (io.MouseDelta.x != 0.0f || io.MouseDelta.y != 0.0f);
}

bool MouseHovers(ImVec2 a, ImVec2 b, ImVec2 list_a, ImVec2 list_b) {
  return MouseHovers(a, b) && ImGui::IsMouseHoveringRect(list_a, list_b, false);
}

bool OverRow(ImVec2 a, ImVec2 b, ImVec2 list_a, ImVec2 list_b) {
  return ImGui::IsMouseHoveringRect(a, b, false) && ImGui::IsMouseHoveringRect(list_a, list_b, false);
}

namespace {
double g_taken_press = -1.0;  // the press (its time) a button acted on when it went down
}  // namespace

bool Pressed() {
  if (!ImGui::IsMouseClicked(ImGuiMouseButton_Left)) return false;
  g_taken_press = ImGui::GetIO().MouseClickedTime[ImGuiMouseButton_Left];
  return true;
}

bool Tapped() {
  if (!ImGui::IsMouseReleased(ImGuiMouseButton_Left)) return false;
  // That press already did something (a button that acts when pressed): its lift is no second tap on whatever the
  // press opened or uncovered.
  if (ImGui::GetIO().MouseClickedTime[ImGuiMouseButton_Left] == g_taken_press) return false;
  // Let go far from where it went down: a swipe (Android's back gesture from the edge too), no tap.
  if (ImGui::GetIO().MouseDragMaxDistanceSqr[ImGuiMouseButton_Left] > 32.0f * 32.0f) return false;
  if (g_drag.list && g_drag.scrolled) return false;
  return !(g_drag.scrolled && g_drag.released_frame >= ImGui::GetFrameCount() - 1);
}

bool ListDragging() { return g_drag.list && g_drag.scrolled; }

void DrawScrollBar(ImDrawList* dl, const ListScroll& s, float content, ImVec2 a, ImVec2 b, float x, float width,
                   ImU32 color) {
  const float view = b.y - a.y;
  if (content <= view || content <= 0.0f) return;
  const float thumb_h = std::max(view * view / content, 24.0f);
  const float thumb_y = a.y + (view - thumb_h) * (s.pos / (content - view));
  dl->AddRectFilled({x, thumb_y}, {x + width, thumb_y + thumb_h}, color, width * 0.5f);
}

}  // namespace coreoflight
