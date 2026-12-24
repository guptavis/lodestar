import type { MasteryLevel } from "@/lib/api";

export function masteryLabel(level: MasteryLevel | undefined): string {
  switch (level) {
    case "NEEDS_WORK":
      return "Needs work";
    case "BUILDING":
      return "Building";
    case "SOLID":
      return "Solid";
    case "NEW":
      return "New";
    default:
      return "";
  }
}
