import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { aiApi } from '../../api/endpoints';
import { useAiStatus } from '../../api/queries';
import { ChatGptPlanBadge } from '../../settings/ChatGptCard';
import { Body, Button, Card, Choice, Field, InlineError, Notice, Screen } from '../../components/ui';

const INSTRUCTIONS = [
  'MORE_CONSTRUCTIVE', 'MORE_PROFESSIONAL', 'MORE_CONCISE', 'EXECUTIVE_ORIENTED', 'REMOVE_DEFENSIVE', 'EMPHASIZE_BUSINESS_VALUE',
  'EMPHASIZE_TEAM_CONTRIBUTION', 'CLARIFY_MANAGER_CONTRIBUTION', 'REMOVE_EXAGGERATION', 'IMPROVE_CLARITY', 'SUGGEST_ALTERNATIVES',
  'PRESENTATION_BULLETS', 'VERBAL_UPDATE', 'TRANSLATE_TR_EN', 'TRANSLATE_EN_TR',
] as const;
type Instruction = (typeof INSTRUCTIONS)[number];

/** AI Communication Coach: rewrites a message without storing it. */
export default function CoachScreen() {
  const { t, i18n } = useTranslation();
  const ai = useAiStatus();
  const [text, setText] = useState('');
  const [instruction, setInstruction] = useState<Instruction>('MORE_CONSTRUCTIVE');
  const run = useMutation({ mutationFn: () => aiApi.refine(text.trim(), instruction, i18n.language === 'en' ? 'en' : 'tr') });

  return (
    <Screen>
      <Notice>{t('coach.hint')}</Notice>
      <ChatGptPlanBadge active={ai.data?.provider === 'chatgpt_subscription'} />
      <Field label={t('coach.input')} value={text} onChangeText={setText} multiline maxLength={8000} testID="coach-input" />
      <Choice label={t('coach.instruction')} options={INSTRUCTIONS} value={instruction} onChange={(v) => v && setInstruction(v)} labelFor={(x) => t(`refine.${x}`)} />
      <Button label={t('coach.run')} loading={run.isPending} disabled={!text.trim()} onPress={() => run.mutate()} testID="coach-run" />
      <InlineError error={run.error} />
      {run.data ? (
        <Card>
          <Body style={{ fontWeight: '600' }}>{t('coach.result')}</Body>
          {run.data.simulated ? <Notice>{t('observations.simulatedNotice')}</Notice> : null}
          <Body selectable>{run.data.refined}</Body>
        </Card>
      ) : null}
    </Screen>
  );
}
