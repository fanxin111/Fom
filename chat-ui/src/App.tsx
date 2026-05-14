import { DocumentUpload } from './components/DocumentUpload'
import { Chat } from './components/Chat'
import './App.css'

function App() {
  return (
    <div className="app-shell">
      <header className="app-header">
        <h1>铸造工艺文档问答</h1>
      </header>
      <main className="app-main">
        <DocumentUpload />
        <Chat />
      </main>
    </div>
  )
}

export default App
