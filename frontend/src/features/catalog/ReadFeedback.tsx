import { ErrorState, Loading } from '../../shared/ui/controls'
import { catalogMessage } from './read'

export function ReadFeedback({ error, retry }: { error?: unknown; retry: () => void }) {
  return error ? <ErrorState retry={retry}>{catalogMessage(error)}</ErrorState> : <Loading />
}
