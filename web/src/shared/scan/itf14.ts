/** ITF-14, the code of outer packages: the only length of ITF that counts, and the only one with a check digit (GS1). */
export const ITF_LENGTH = 14;
const ITF_14 = /^\d{14}$/;

/** The digits with their check digit: every other one counts three times, from the right. */
function hasCheckDigit(digits: string): boolean {
  const sum = [...digits].reduce((total, digit, index) => total + Number(digit) * (index % 2 === 0 ? 3 : 1), 0);
  return sum % 10 === 0;
}

/** W04.4: ITF has no check of its own, and a part of the bars is a valid shorter code. */
export const isItf14 = (text: string): boolean => ITF_14.test(text) && hasCheckDigit(text);
