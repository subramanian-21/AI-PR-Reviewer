import type { RepoDetail } from '../../api/types';

export interface TabProps {
  detail: RepoDetail;
  reload: () => void;
}
