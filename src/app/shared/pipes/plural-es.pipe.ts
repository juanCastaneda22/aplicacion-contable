import { Pipe, PipeTransform } from '@angular/core';

@Pipe({
  name: 'pluralEs',
  standalone: true,
})
export class PluralEsPipe implements PipeTransform {
  transform(count: number, singular: string, plural: string, zeroText?: string): string {
    if (count <= 0) {
      return zeroText ?? `Sin ${plural}`;
    }
    if (count === 1) {
      return `1 ${singular}`;
    }
    return `${count} ${plural}`;
  }
}
