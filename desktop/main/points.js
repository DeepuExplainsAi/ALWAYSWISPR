// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
// Port of Points.kt: spoken points as a numbered list, when no AI can be reached.
const NUMBERS = ["first|pehla|pahla|one|1|ek|पहला|एक", "second|doosra|dusra|two|2|do|दूसरा|दो",
  "third|teesra|tisra|three|3|teen|तीसरा|तीन", "fourth|chautha|four|4|char|चौथा|चार", "fifth|paanchva|panchva|five|5|paanch|पांचवा|पांच"];
const ALL = NUMBERS.join("|"), POINT = "(?:point|number|पॉइंट|नंबर)", EDGE = "[\\p{L}\\p{M}\\p{N}]";
const MARK = new RegExp(`(?<!${EDGE})(?:(${ALL}) ${POINT}|${POINT} (${ALL}))(?!${EDGE})[ ,:.-]*`, "giu");

function layout(text) {
  const marks = [...text.matchAll(MARK)];
  if (marks.length < 2 || !marks.every((m, i) => NUMBERS[i]?.split("|").includes((m[1] || m[2]).toLowerCase()))) return text;
  const items = marks.map((m, i) => {
    const t = text.slice(m.index + m[0].length, marks[i + 1]?.index).trim().replace(/[,.।]+$/, "");
    return `${i + 1}. ${t.charAt(0).toUpperCase()}${t.slice(1)}`;
  });
  return [text.slice(0, marks[0].index).trim(), ...items].filter(Boolean).join("\n");
}

module.exports = { layout };
