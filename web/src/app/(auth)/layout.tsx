export default function AuthLayout({
  children,
}: {
  children: React.ReactNode
}) {
  return (
    <main className="flex min-h-svh flex-col items-center justify-center px-4 py-8">
      <div className="w-full max-w-sm">
        <p className="mb-6 text-center font-heading text-xl font-semibold">
          Trening generator
        </p>
        {children}
      </div>
    </main>
  )
}
